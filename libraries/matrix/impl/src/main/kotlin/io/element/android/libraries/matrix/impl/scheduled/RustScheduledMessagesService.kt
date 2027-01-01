/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.scheduled

import io.element.android.libraries.core.extensions.mapCatchingExceptions
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.asEventId
import io.element.android.libraries.matrix.api.media.GalleryItemInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.scheduled.ScheduledFile
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessagesService
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.api.scheduled.UploadedFile
import io.element.android.libraries.matrix.impl.media.map
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.json.JSONArray
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.AttachmentKind
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.DelayedEventUpdateAction
import org.matrix.rustcomponents.sdk.FormattedBody
import org.matrix.rustcomponents.sdk.MessageFormat
import org.matrix.rustcomponents.sdk.UploadParameters
import org.matrix.rustcomponents.sdk.UploadSource
import timber.log.Timber
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Schedules through the SDK, which encrypts in encrypted rooms. The SDK has no call listing the delayed events, so
 * they are read from the homeserver's MSC4140 endpoint. The contents of those scheduled here are also kept in
 * [contentsFile], for the case that an encrypted one can't be decrypted.
 *
 * Each file is an event of its own. Those scheduled together have the same [SCHEDULED_KEY], and are one message here.
 */
class RustScheduledMessagesService(
    private val client: Client,
    private val sessionDispatcher: CoroutineDispatcher,
    private val contentsFile: File,
) : ScheduledMessagesService {
    private val _messages = MutableStateFlow<List<ScheduledMessage>>(emptyList())
    override val messages: StateFlow<List<ScheduledMessage>> = _messages.asStateFlow()

    /** The events of each message of the last [refresh], by the message's ID. */
    @Volatile
    private var events: Map<String, List<DelayedMessage>> = emptyMap()

    override suspend fun refresh(): Result<Unit> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val (code, json) = request("/_matrix/client/unstable/org.matrix.msc4140/delayed_events")
            json ?: error("Listing delayed events failed: HTTP $code")
            val stored = readContents()
            val delayed = parse(json).map { event ->
                event.encrypted?.let { event.copy(content = stored[event.delayId] ?: decrypt(event.roomId, it)) } ?: event
            }
            // The contents of those sent or cancelled since are no longer needed.
            val kept = stored.filterKeys { id -> delayed.any { it.delayId == id } }
            if (kept.size != stored.size) writeContents(kept)
            val grouped = grouped(delayed)
            events = grouped.associateBy { it.first().delayId }
            _messages.value = grouped.map { it.toScheduledMessage() }
        }
    }

    private suspend fun decrypt(roomId: RoomId, content: JSONObject): JSONObject? = runCatchingExceptions {
        client.getRoom(roomId.value)?.use { it.decryptOwnContent(content.toString()) }?.let(::JSONObject)
    }
        .onFailure { Timber.w(it, "Failed to decrypt a scheduled message") }
        .getOrNull()

    /** A request the SDK has no call for. Returns the status, and the response if it succeeded. */
    private suspend fun request(path: String, body: JSONObject? = null): Pair<Int, JSONObject?> {
        val url = URL(client.homeserver().trimEnd('/') + path)
        fun send(): Pair<Int, JSONObject?> {
            val connection = url.openConnection() as HttpURLConnection
            return try {
                connection.setRequestProperty("Authorization", "Bearer ${client.session().accessToken}")
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = connection.responseCode
                code to if (code == 200) JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) else null
            } finally {
                connection.disconnect()
            }
        }
        val result = send()
        if (result.first != 401) return result
        // Where the sign-in is MAS the token lasts minutes: a request of the SDK's renews it.
        runCatchingExceptions { client.requestOpenidToken() }
        return send()
    }

    override suspend fun schedule(
        roomId: RoomId,
        body: String,
        htmlBody: String?,
        sendAtMillis: Long,
        relation: ScheduledRelation,
    ): Result<Unit> {
        return schedule(roomId, listOf(textContent(body, htmlBody ?: markdownToHtml(body)).with(relation)), sendAtMillis)
            .onSuccess { refresh() }
    }

    override suspend fun uploadFiles(
        roomId: RoomId,
        files: List<GalleryItemInfo>,
        caption: String?,
        formattedCaption: String?,
    ): Result<List<UploadedFile>> {
        val uploaded = mutableListOf<UploadedFile>()
        var isDone = false
        try {
            return withContext(sessionDispatcher) {
                runCatchingExceptions {
                    val room = client.getRoom(roomId.value) ?: error("Not a joined room: $roomId")
                    room.use {
                        files.forEachIndexed { index, file ->
                            val isLast = index == files.lastIndex
                            val params = UploadParameters(
                                source = UploadSource.File(file.file.path),
                                caption = caption.takeIf { isLast },
                                formattedCaption = formattedCaption?.takeIf { isLast }?.let { FormattedBody(body = it, format = MessageFormat.Html) },
                                mentions = null,
                                inReplyTo = null,
                            )
                            uploaded += UploadedFile(room.uploadAttachment(params, file.toAttachmentKind()))
                        }
                    }
                    uploaded.toList()
                }
            }.also { isDone = it.isSuccess }
        } finally {
            // Also when it's stopped halfway.
            if (!isDone) withContext(NonCancellable) { deleteFiles(uploaded.map { JSONObject(it.content) }) }
        }
    }

    override suspend fun scheduleFiles(
        roomId: RoomId,
        files: List<UploadedFile>,
        sendAtMillis: Long,
        relation: ScheduledRelation,
    ): Result<Unit> {
        val contents = files.map { JSONObject(it.content) }
        // Like the files sent right away: the reply goes with the last.
        val related = contents.mapIndexed { index, content ->
            content.with(if (index == contents.lastIndex) relation else ScheduledRelation(relation.threadRoot))
        }
        return schedule(roomId, related, sendAtMillis)
            .onSuccess { refresh() }
            .onFailure { deleteFiles(contents) }
    }

    /** Schedules what is one message here, all of it or nothing. */
    private suspend fun schedule(roomId: RoomId, contents: List<JSONObject>, sendAtMillis: Long): Result<Unit> = withContext(sessionDispatcher) {
        val scheduled = mutableMapOf<String, JSONObject>()
        runCatchingExceptions {
            val room = client.getRoom(roomId.value) ?: error("Not a joined room: $roomId")
            val group = UUID.randomUUID().toString()
            val delay = (sendAtMillis - System.currentTimeMillis()).coerceAtLeast(1_000L)
            room.use {
                // One after another, each with a longer delay: the homeserver sends them in this order.
                contents.forEachIndexed { index, content ->
                    val marked = if (content.mediaUris().isEmpty()) content else content.copy().put(SCHEDULED_KEY, JSONObject().put("group", group))
                    val delayId = room.sendDelayedEvent(
                        eventType = "m.room.message",
                        content = marked.toString(),
                        delayMs = (delay + index * PART_INTERVAL_MILLIS).toULong(),
                    )
                    scheduled[delayId] = marked
                }
            }
            writeContents(readContents() + scheduled)
        }.onFailure {
            scheduled.keys.forEach { delayId ->
                runCatchingExceptions { client.updateDelayedEvent(delayId, DelayedEventUpdateAction.CANCEL) }
            }
        }
    }

    override suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit> {
        val parts = events[delayId] ?: return Result.failure(IllegalStateException("Not a scheduled message: $delayId"))
        val contents = parts.map { it.content ?: return Result.failure(IllegalStateException("Its content can't be read: $delayId")) }
        return schedule(parts.first().roomId, contents.dropLast(1) + contents.last().withBody(body), sendAtMillis)
            .mapCatchingExceptions { update(parts, DelayedEventUpdateAction.CANCEL).getOrThrow() }
    }

    override suspend fun cancel(delayId: String): Result<Unit> {
        val parts = events[delayId] ?: return Result.failure(IllegalStateException("Not a scheduled message: $delayId"))
        return update(parts, DelayedEventUpdateAction.CANCEL) { cancelled ->
            // Only files uploaded to be scheduled: another app may have scheduled one that's used elsewhere.
            deleteFiles(cancelled.mapNotNull { it.content }.filter { it.has(SCHEDULED_KEY) })
        }
    }

    override suspend fun sendNow(delayId: String): Result<Unit> {
        val parts = events[delayId] ?: return Result.failure(IllegalStateException("Not a scheduled message: $delayId"))
        return update(parts, DelayedEventUpdateAction.SEND)
    }

    /** Sends or cancels the events of a message, in order; [onUpdated] gets those it worked for. */
    private suspend fun update(
        parts: List<DelayedMessage>,
        action: DelayedEventUpdateAction,
        onUpdated: suspend (List<DelayedMessage>) -> Unit = {},
    ): Result<Unit> {
        val updated = mutableListOf<DelayedMessage>()
        return withContext(sessionDispatcher) {
            runCatchingExceptions {
                parts.forEach {
                    client.updateDelayedEvent(it.delayId, action)
                    updated += it
                }
            }
        }.also {
            onUpdated(updated)
            refresh()
        }
    }

    /**
     * Deletes files no message uses. Matrix has no request for it: where the homeserver doesn't have the module
     * (telemat-server, own_media.py), they stay there, unseen.
     */
    private suspend fun deleteFiles(contents: List<JSONObject>) = withContext(sessionDispatcher) {
        val uris = contents.flatMap { it.mediaUris() }
        if (uris.isEmpty()) return@withContext
        runCatchingExceptions {
            val (code, json) = request("/_synapse/client/telemat/delete_media", JSONObject().put("uris", JSONArray(uris)))
            json ?: Timber.w("Unused files weren't deleted: HTTP $code")
        }.onFailure { Timber.w(it, "Unused files weren't deleted") }
        Unit
    }

    private fun readContents(): Map<String, JSONObject> = runCatching { parseStored(JSONObject(contentsFile.readText())) }.getOrElse { emptyMap() }

    private fun writeContents(contents: Map<String, JSONObject>) {
        runCatching { contentsFile.writeText(JSONObject(contents).toString()) }
    }

    /**
     * One delayed event.
     *
     * @param content what it sends, or null where this device can't read it.
     * @param encrypted its content as it is on the homeserver, if it's encrypted.
     */
    internal data class DelayedMessage(
        val delayId: String,
        val roomId: RoomId,
        val content: JSONObject?,
        val encrypted: JSONObject?,
        val sendAtMillis: Long,
    )

    companion object {
        /** On events with files scheduled here: which of them were scheduled together, in `group`. */
        private const val SCHEDULED_KEY = "app.telemat.scheduled"

        /** How much later each file is sent than the one before it, so that they arrive in order. */
        private const val PART_INTERVAL_MILLIS = 1_000L

        /** Synapse lists `delayed_events` with `delay` and `running_since`; newer MSC4140 `scheduled` with `delay_ms`. */
        internal fun parse(json: JSONObject): List<DelayedMessage> {
            return items(json).mapNotNull { item ->
                val type = item.optString("type")
                if (item.has("state_key") || (type != "m.room.message" && type != "m.room.encrypted")) return@mapNotNull null
                val since = item.optLong("running_since", item.optLong("delayed_since_ts"))
                val delay = item.optLong("delay", item.optLong("delay_ms"))
                val content = item.optJSONObject("content")
                DelayedMessage(
                    delayId = item.getString("delay_id"),
                    roomId = RoomId(item.getString("room_id")),
                    content = content.takeIf { type == "m.room.message" },
                    encrypted = content.takeIf { type == "m.room.encrypted" },
                    sendAtMillis = since + delay,
                )
            }.sortedBy { it.sendAtMillis }
        }

        /** The events that are one message here, in the order they're sent. */
        internal fun grouped(events: List<DelayedMessage>): List<List<DelayedMessage>> = events
            .groupBy { event ->
                event.content?.optJSONObject(SCHEDULED_KEY)?.stringOrNull("group")?.let { "${event.roomId} $it" } ?: event.delayId
            }
            .values
            .toList()

        internal fun List<DelayedMessage>.toScheduledMessage() = ScheduledMessage(
            delayId = first().delayId,
            roomId = first().roomId,
            body = last().content?.writtenText(),
            sendAtMillis = first().sendAtMillis,
            files = mapNotNull { it.content?.toScheduledFile() },
        )

        /** What was written: a file without a caption has its name as the body. */
        private fun JSONObject.writtenText(): String? = when {
            mediaUris().isEmpty() -> bodyOrNull()
            fileName() == bodyOrNull() -> ""
            else -> bodyOrNull()
        }

        private fun JSONObject.fileName(): String? = stringOrNull("filename") ?: bodyOrNull()

        private fun JSONObject.toScheduledFile(): ScheduledFile? {
            if (mediaUris().isEmpty()) return null
            val kind = when (optString("msgtype")) {
                "m.image" -> ScheduledFile.Kind.Photo
                "m.video" -> ScheduledFile.Kind.Video
                else -> ScheduledFile.Kind.Other
            }
            val info = optJSONObject("info")
            val preview = when (kind) {
                ScheduledFile.Kind.Other -> null
                // A small photo has no thumbnail.
                ScheduledFile.Kind.Photo -> info?.source("thumbnail_url", "thumbnail_file") ?: source("url", "file")
                ScheduledFile.Kind.Video -> info?.source("thumbnail_url", "thumbnail_file")
            }
            return ScheduledFile(fileName().orEmpty(), kind, preview)
        }

        private fun JSONObject.source(urlKey: String, fileKey: String): MediaSource? {
            val file = optJSONObject(fileKey)
            return if (file != null) {
                MediaSource(file.optString("url"), JSONObject().put("file", file).toString())
            } else {
                stringOrNull(urlKey)?.let { MediaSource(it) }
            }
        }

        /** The uploaded files of a message: the file itself and its small picture. */
        internal fun JSONObject.mediaUris(): List<String> {
            val info = optJSONObject("info")
            return listOfNotNull(
                stringOrNull("url"),
                optJSONObject("file")?.stringOrNull("url"),
                info?.stringOrNull("thumbnail_url"),
                info?.optJSONObject("thumbnail_file")?.stringOrNull("url"),
            ).filter { it.startsWith("mxc://") }
        }

        /** The same message in a thread, or answering another one. */
        internal fun JSONObject.with(relation: ScheduledRelation): JSONObject {
            val answered = relation.inReplyTo ?: relation.threadRoot?.asEventId() ?: return this
            val relatesTo = JSONObject().put("m.in_reply_to", JSONObject().put("event_id", answered.value))
            relation.threadRoot?.let {
                // Apps without threads show it as a reply.
                relatesTo.put("rel_type", "m.thread").put("event_id", it.value).put("is_falling_back", relation.inReplyTo == null)
            }
            return copy().put("m.relates_to", relatesTo).apply {
                relation.inReplyToSender?.let { put("m.mentions", JSONObject().put("user_ids", JSONArray(listOf(it.value)))) }
            }
        }

        private fun GalleryItemInfo.toAttachmentKind(): AttachmentKind = when (this) {
            is GalleryItemInfo.Image -> AttachmentKind.Image(imageInfo.map(), thumbnailFile?.path?.let(UploadSource::File))
            is GalleryItemInfo.Video -> AttachmentKind.Video(videoInfo.map(), thumbnailFile?.path?.let(UploadSource::File))
            is GalleryItemInfo.Audio -> AttachmentKind.Audio(audioInfo.map())
            is GalleryItemInfo.MediaFile -> AttachmentKind.File(fileInfo.map())
        }

        /** The contents kept on this device; versions before 2026-12-30 kept only the texts. */
        internal fun parseStored(json: JSONObject): Map<String, JSONObject> = json.keys().asSequence().associateWith { id ->
            json.optJSONObject(id) ?: JSONObject().put("msgtype", "m.text").put("body", json.getString(id))
        }

        /** The same message with another text; with the same one its formatting stays too. */
        internal fun JSONObject.withBody(body: String): JSONObject {
            if (body == writtenText()) return this
            val changed = copy()
            if (mediaUris().isNotEmpty()) {
                val name = fileName()
                if (body.isEmpty()) {
                    changed.remove("filename")
                    return changed.put("body", name).withHtml(null)
                }
                changed.put("filename", name)
            }
            return changed.put("body", body).withHtml(markdownToHtml(body))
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

        private fun JSONObject.bodyOrNull(): String? = stringOrNull("body")

        private fun JSONObject.stringOrNull(key: String): String? = (opt(key) as? String)?.takeIf { it.isNotEmpty() }

        private fun JSONObject.copy() = JSONObject(toString())

        private fun items(json: JSONObject): List<JSONObject> {
            val items = json.optJSONArray("delayed_events") ?: json.optJSONArray("scheduled") ?: return emptyList()
            return (0 until items.length()).map { items.getJSONObject(it) }
        }
    }
}
