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
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.DelayedEventUpdateAction
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Schedules through the SDK, which encrypts in encrypted rooms. The SDK has no call listing the delayed events, so
 * they are read from the homeserver's MSC4140 endpoint. One scheduled in an encrypted chat is encrypted, and the SDK
 * can't decrypt it, so the texts of those scheduled here are kept in [textsFile], to show and change them.
 */
class RustScheduledMessagesService(
    private val client: Client,
    private val sessionDispatcher: CoroutineDispatcher,
    private val textsFile: File,
) : ScheduledMessagesService {
    private val _messages = MutableStateFlow<List<ScheduledMessage>>(emptyList())
    override val messages: StateFlow<List<ScheduledMessage>> = _messages.asStateFlow()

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
            val texts = readTexts()
            val messages = parse(json).map { it.copy(body = it.body ?: texts.optString(it.delayId).takeIf { b -> b.isNotEmpty() }) }
            // The texts of those sent or cancelled since are no longer needed.
            val kept = JSONObject()
            messages.forEach { m -> texts.optString(m.delayId).takeIf { it.isNotEmpty() }?.let { kept.put(m.delayId, it) } }
            if (kept.length() != texts.length()) writeTexts(kept)
            _messages.value = messages
        }
    }

    override suspend fun schedule(roomId: RoomId, body: String, htmlBody: String?, sendAtMillis: Long): Result<Unit> =
        withContext(sessionDispatcher) {
            runCatchingExceptions {
                val content = JSONObject()
                    .put("msgtype", "m.text")
                    .put("body", body)
                if (htmlBody != null) {
                    content.put("format", "org.matrix.custom.html").put("formatted_body", htmlBody)
                }
                val room = client.getRoom(roomId.value) ?: error("Not a joined room: $roomId")
                val delayId = room.use {
                    it.sendDelayedEvent(
                        eventType = "m.room.message",
                        content = content.toString(),
                        delayMs = (sendAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L).toULong(),
                    )
                }
                writeTexts(readTexts().put(delayId, body))
            }
        }.onSuccess { refresh() }

    override suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit> {
        val old = _messages.value.firstOrNull { it.delayId == delayId }
            ?: return Result.failure(IllegalStateException("Not a scheduled message: $delayId"))
        return schedule(old.roomId, body, null, sendAtMillis).mapCatching { cancel(delayId).getOrThrow() }
    }

    override suspend fun cancel(delayId: String): Result<Unit> = update(delayId, DelayedEventUpdateAction.CANCEL)

    private fun readTexts(): JSONObject =
        runCatching { JSONObject(textsFile.readText()) }.getOrElse { JSONObject() }

    private fun writeTexts(texts: JSONObject) {
        runCatching { textsFile.writeText(texts.toString()) }
    }

    override suspend fun sendNow(delayId: String): Result<Unit> = update(delayId, DelayedEventUpdateAction.SEND)

    private suspend fun update(delayId: String, action: DelayedEventUpdateAction): Result<Unit> =
        withContext(sessionDispatcher) {
            runCatchingExceptions { client.updateDelayedEvent(delayId, action) }
        }.onSuccess { refresh() }

    companion object {
        /** Synapse lists `delayed_events` with `delay` and `running_since`; newer MSC4140 `scheduled` with `delay_ms`. */
        internal fun parse(json: JSONObject): List<ScheduledMessage> {
            val items = json.optJSONArray("delayed_events") ?: json.optJSONArray("scheduled") ?: return emptyList()
            return (0 until items.length()).mapNotNull { i ->
                val item = items.getJSONObject(i)
                val type = item.optString("type")
                if (item.has("state_key") || (type != "m.room.message" && type != "m.room.encrypted")) return@mapNotNull null
                val since = item.optLong("running_since", item.optLong("delayed_since_ts"))
                val delay = item.optLong("delay", item.optLong("delay_ms"))
                ScheduledMessage(
                    delayId = item.getString("delay_id"),
                    roomId = RoomId(item.getString("room_id")),
                    body = item.optJSONObject("content")?.optString("body")?.takeIf { it.isNotEmpty() },
                    sendAtMillis = since + delay,
                )
            }.sortedBy { it.sendAtMillis }
        }
    }
}
