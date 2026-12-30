/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.scheduled

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessagesService
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.DelayedEventUpdateAction
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Schedules through the SDK, which encrypts in encrypted rooms. The SDK has no call listing the delayed events, so
 * they are read from the homeserver's MSC4140 endpoint. One scheduled in an encrypted chat is encrypted, and the SDK
 * can't decrypt it, so the contents of those scheduled here are kept in [contentsFile], to show and change them.
 */
class RustScheduledMessagesService(
    private val client: Client,
    private val sessionDispatcher: CoroutineDispatcher,
    private val contentsFile: File,
) : ScheduledMessagesService {
    private val _messages = MutableStateFlow<List<ScheduledMessage>>(emptyList())
    override val messages: StateFlow<List<ScheduledMessage>> = _messages.asStateFlow()

    /** What each message of the last [refresh] sends, where this device can read it. */
    @Volatile
    private var contents: Map<String, JSONObject> = emptyMap()

    override suspend fun refresh(): Result<Unit> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val url = URL(client.homeserver().trimEnd('/') + "/_matrix/client/unstable/org.matrix.msc4140/delayed_events")
            fun list(): Pair<Int, JSONObject?> {
                val connection = url.openConnection() as HttpURLConnection
                return try {
                    connection.setRequestProperty("Authorization", "Bearer ${client.session().accessToken}")
                    connection.connectTimeout = 15_000
                    connection.readTimeout = 30_000
                    val code = connection.responseCode
                    code to if (code == 200) JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) else null
                } finally {
                    connection.disconnect()
                }
            }
            var result = list()
            if (result.first == 401) {
                // Where the sign-in is MAS the token lasts minutes: a request of the SDK's renews it.
                runCatchingExceptions { client.requestOpenidToken() }
                result = list()
            }
            val json = result.second ?: error("Listing delayed events failed: HTTP ${result.first}")
            val stored = readContents()
            val messages = parse(json)
            contents = (parseContents(json) + stored).filterKeys { id -> messages.any { it.delayId == id } }
            // The contents of those sent or cancelled since are no longer needed.
            val kept = stored.filterKeys { it in contents }
            if (kept.size != stored.size) writeContents(kept)
            _messages.value = messages.map { it.copy(body = it.body ?: contents[it.delayId]?.bodyOrNull()) }
        }
    }

    override suspend fun schedule(roomId: RoomId, body: String, htmlBody: String?, sendAtMillis: Long): Result<Unit> {
        return schedule(roomId, textContent(body, htmlBody ?: markdownToHtml(body)), sendAtMillis)
    }

    private suspend fun schedule(roomId: RoomId, content: JSONObject, sendAtMillis: Long): Result<Unit> =
        withContext(sessionDispatcher) {
            runCatchingExceptions {
                val room = client.getRoom(roomId.value) ?: error("Not a joined room: $roomId")
                val delayId = room.use {
                    it.sendDelayedEvent(
                        eventType = "m.room.message",
                        content = content.toString(),
                        delayMs = (sendAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L).toULong(),
                    )
                }
                writeContents(readContents() + (delayId to content))
            }
        }.onSuccess { refresh() }

    override suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit> {
        val old = _messages.value.firstOrNull { it.delayId == delayId }
            ?: return Result.failure(IllegalStateException("Not a scheduled message: $delayId"))
        val content = contents[delayId]?.withBody(body) ?: textContent(body, markdownToHtml(body))
        return schedule(old.roomId, content, sendAtMillis).mapCatching { cancel(delayId).getOrThrow() }
    }

    override suspend fun cancel(delayId: String): Result<Unit> = update(delayId, DelayedEventUpdateAction.CANCEL)

    private fun readContents(): Map<String, JSONObject> = runCatching { parseStored(JSONObject(contentsFile.readText())) }.getOrElse { emptyMap() }

    private fun writeContents(contents: Map<String, JSONObject>) {
        runCatching { contentsFile.writeText(JSONObject(contents).toString()) }
    }

    override suspend fun sendNow(delayId: String): Result<Unit> = update(delayId, DelayedEventUpdateAction.SEND)

    private suspend fun update(delayId: String, action: DelayedEventUpdateAction): Result<Unit> =
        withContext(sessionDispatcher) {
            runCatchingExceptions { client.updateDelayedEvent(delayId, action) }
        }.onSuccess { refresh() }

    companion object {
        /** Synapse lists `delayed_events` with `delay` and `running_since`; newer MSC4140 `scheduled` with `delay_ms`. */
        internal fun parse(json: JSONObject): List<ScheduledMessage> {
            return items(json).mapNotNull { item ->
                val type = item.optString("type")
                if (item.has("state_key") || (type != "m.room.message" && type != "m.room.encrypted")) return@mapNotNull null
                val since = item.optLong("running_since", item.optLong("delayed_since_ts"))
                val delay = item.optLong("delay", item.optLong("delay_ms"))
                ScheduledMessage(
                    delayId = item.getString("delay_id"),
                    roomId = RoomId(item.getString("room_id")),
                    body = item.optJSONObject("content")?.bodyOrNull(),
                    sendAtMillis = since + delay,
                )
            }.sortedBy { it.sendAtMillis }
        }

        /** The contents of those listed that aren't encrypted, by delay ID. */
        internal fun parseContents(json: JSONObject): Map<String, JSONObject> = items(json).mapNotNull { item ->
            item.optJSONObject("content")?.takeIf { it.bodyOrNull() != null }?.let { item.getString("delay_id") to it }
        }.toMap()

        /** The contents kept on this device; versions before 2026-12-30 kept only the texts. */
        internal fun parseStored(json: JSONObject): Map<String, JSONObject> = json.keys().asSequence().associateWith { id ->
            json.optJSONObject(id) ?: JSONObject().put("msgtype", "m.text").put("body", json.getString(id))
        }

        /** The same message with another text; with the same one its formatting stays too. */
        internal fun JSONObject.withBody(body: String): JSONObject {
            if (body == bodyOrNull()) return this
            return JSONObject(toString()).put("body", body).withHtml(markdownToHtml(body))
        }

        internal fun textContent(body: String, html: String?): JSONObject = JSONObject().put("msgtype", "m.text").put("body", body).withHtml(html)

        private fun JSONObject.withHtml(html: String?): JSONObject = apply {
            remove("format")
            remove("formatted_body")
            if (html != null) put("format", "org.matrix.custom.html").put("formatted_body", html)
        }

        private val markdownExtensions = listOf(StrikethroughExtension.create())
        private val markdownParser = Parser.builder().extensions(markdownExtensions).build()
        private val htmlRenderer = HtmlRenderer.builder().extensions(markdownExtensions).softbreak("<br>\n").build()

        /** The formatting the SDK gives a message sent right away, which it doesn't for delayed events. Null without any. */
        internal fun markdownToHtml(markdown: String): String? {
            val html = htmlRenderer.render(markdownParser.parse(markdown)).trim()
            val inline = html.removePrefix("<p>").removeSuffix("</p>")
            return if ("<p>" in inline) html else inline.takeIf { '<' in it }
        }

        private fun JSONObject.bodyOrNull(): String? = optString("body").takeIf { it.isNotEmpty() }

        private fun items(json: JSONObject): List<JSONObject> {
            val items = json.optJSONArray("delayed_events") ?: json.optJSONArray("scheduled") ?: return emptyList()
            return (0 until items.length()).map { items.getJSONObject(it) }
        }
    }
}
