/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Hidden events with a participant's parts: `{segments: [{start, end, text}], summary?}`, times in ms; summary: they want one. */
const val CALL_TRANSCRIPT_TYPE = "app.telemat.call.transcript"

/** Marks the message with a whole call's transcript: `{from, to, summary?}`. */
const val CALL_TRANSCRIPT_OF_KEY = "app.telemat.call.transcript_of"

// Soon enough for the others to read along.
private val FLUSH_INTERVAL = 20.seconds
private val RETRY_DELAY = 3.seconds

// The most lines shown in the call.
private const val MAX_SHOWN_LINES = 200

// How long a call can still be going on after the user left, for the last one to leave to post the transcript.
private val WATCH_AFTER_LEAVING = 15.minutes

// Parts of calls before this aren't part of the next one's transcript.
private const val MAX_CALL_MS = 12 * 3600_000L

// Room for the formatting, under the 64 KB limit of an event.
private const val MAX_MESSAGE_CHARS = 30_000

/** Something said in a call. */
data class CallLine(val start: Long, val end: Long, val text: String, val name: String)

/** How the transcription is going, for the bar in the call. */
data class TranscriptionProgress(val lines: List<CallLine> = emptyList(), val pending: Int = 0, val hasFailed: Boolean = false)

/**
 * Transcribes the user's own part of a call (telemat-server docs/FORMAT.md, the same as Telemat Web): the utterances
 * go to the homeserver's speech-to-text and the texts are shared in the room as encrypted, hidden events. The last
 * one to leave posts everyone's parts, in order, as a message, with a summary if they want one.
 */
class CallTranscriber(
    private val room: JoinedRoom,
    private val server: TelematServer,
    private val scope: CoroutineScope,
    private val wantsSummary: () -> Boolean,
    private val assistantLanguages: () -> List<String>,
    private val tell: (String) -> Unit,
    private val onChange: () -> Unit,
) {
    private data class Segment(val start: Long, val end: Long, val text: String)

    private class Audio(val wav: ByteArray, val start: Long, val end: Long)

    private val audio = Channel<Audio>(capacity = Channel.UNLIMITED)
    private val pending = mutableListOf<Segment>()
    private val lock = Mutex()
    private val transcribing = AtomicInteger()

    @Volatile private var hasFailed = false
    @Volatile private var hasToldWhy = false
    private var worker: Job? = null
    private var flusher: Job? = null

    /** Starts taking the user's utterances, on joining the call. */
    fun start() {
        if (worker != null) return
        worker = scope.launch {
            for (item in audio) {
                runCatchingExceptions {
                    runCatchingExceptions { server.transcribe(item.wav) }.getOrElse {
                        delay(RETRY_DELAY)
                        server.transcribe(item.wav)
                    }
                }
                    .onSuccess { text ->
                        hasFailed = false
                        if (text.isNotBlank()) lock.withLock { pending.add(Segment(item.start, item.end, text)) }
                    }
                    .onFailure {
                        Timber.w(it, "Couldn't transcribe a part of the call")
                        hasFailed = true
                    }
                transcribing.decrementAndGet()
                onChange()
            }
        }
        flusher = scope.launch {
            while (isActive) {
                delay(FLUSH_INTERVAL)
                flush()
            }
        }
    }

    /** An utterance from Element Call's page, as WAV. */
    fun onAudio(wav: ByteArray, start: Long, end: Long) {
        transcribing.incrementAndGet()
        if (audio.trySend(Audio(wav, start, end)).isFailure) transcribing.decrementAndGet()
        onChange()
    }

    /** What was said in this call so far: what the others shared, and this user's part. */
    suspend fun progress(): TranscriptionProgress {
        val since = maxOf(lastPosted()?.time ?: 0L, System.currentTimeMillis() - MAX_CALL_MS)
        val mine = lock.withLock { pending.toList() }
        val myName = if (mine.isEmpty()) "" else nameOf(room.sessionId.value)
        val lines = (sharedLines(since) + mine.map { CallLine(it.start, it.end, it.text, myName) }).sortedBy { it.start }
        return TranscriptionProgress(lines.takeLast(MAX_SHOWN_LINES), transcribing.get(), hasFailed)
    }

    /** On leaving the call: the parts still being transcribed are shared, then the last one to leave posts it all. Ends when that's done. */
    suspend fun finish() {
        val worker = worker ?: return
        val leftAt = System.currentTimeMillis()
        audio.close()
        flusher?.cancel()
        worker.join()
        flush()
        val summary = scope.launch { sumUpLater(leftAt) }
        if (room.info().activeRoomCallParticipants.none { it != room.sessionId }) {
            // Others' last parts may still be on their way.
            delay(5.seconds)
            postTranscript(leftAt)
        } else {
            val hasEnded = withTimeoutOrNull(WATCH_AFTER_LEAVING) {
                room.roomInfoFlow.first { it.activeRoomCallParticipants.isEmpty() }
            } != null
            if (hasEnded) {
                // The last one to leave posts it, and may sum it up first; only if they don't, one of those who left before.
                delay(Random.nextLong(30_000, 40_000))
                postTranscript(leftAt)
            }
        }
        summary.join()
    }

    private suspend fun flush() {
        val segments = lock.withLock { pending.toList() }
        if (segments.isEmpty()) return
        val content = JSONObject().put(
            "segments",
            JSONArray(segments.map { JSONObject().put("start", it.start).put("end", it.end).put("text", it.text) }),
        )
        if (wantsSummary()) content.put("summary", true)
        room.sendRaw(CALL_TRANSCRIPT_TYPE, content.toString())
            .onSuccess { lock.withLock { pending.subList(0, segments.size).clear() } }
            .onFailure {
                Timber.w(it, "Couldn't share the call transcript")
                tellWhy(it)
            }
    }

    /** Once in a call: without this, the transcript would just never come. */
    private fun tellWhy(failure: Throwable) {
        if (hasToldWhy) return
        hasToldWhy = true
        val isUnverified = failure.message.orEmpty().contains("unsigned devices")
        tell(if (isUnverified) "No transcript: one of your devices isn't verified. Check your devices in the settings." else "The transcript couldn't be sent")
    }

    /** The message with the last call's transcript. */
    private suspend fun lastPosted(): RoomEvent? = room.cachedEvents("m.room.message").lastOrNull { it.content.has(CALL_TRANSCRIPT_OF_KEY) }

    /** What everyone said since then, as far as it was shared, in order. */
    private suspend fun sharedLines(since: Long): List<CallLine> {
        val names = mutableMapOf<String, String>()
        return room.cachedEvents(CALL_TRANSCRIPT_TYPE)
            .filter { it.time > since }
            .flatMap { event ->
                val name = names.getOrPut(event.sender) { nameOf(event.sender) }
                val segments = event.content.optJSONArray("segments") ?: JSONArray()
                (0 until segments.length()).mapNotNull { i ->
                    val segment = segments.optJSONObject(i) ?: return@mapNotNull null
                    val text = segment.optString("text").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    CallLine(segment.optLong("start"), segment.optLong("end"), text, name)
                }
            }
            .sortedBy { it.start }
    }

    private suspend fun nameOf(userId: String) = room.userDisplayName(UserId(userId)).getOrNull() ?: userId

    /** The call in a few lines; null when the user doesn't want that or the server can't. */
    private suspend fun summaryOf(lines: List<CallLine>): String? {
        val languages = assistantLanguages()
        if (languages.isEmpty() || !wantsSummary()) return null
        return runCatchingExceptions { server.summarizeCall(lines, languages) }
            .onFailure { Timber.w(it, "Couldn't sum up the call") }
            .getOrNull()
    }

    private suspend fun postTranscript(leftAt: Long) {
        val last = lastPosted()
        // Someone else posted it already.
        if (last != null && last.time > leftAt - 60_000) return
        val lines = sharedLines(maxOf(last?.time ?: 0L, leftAt - MAX_CALL_MS))
        if (lines.isEmpty()) return
        val summary = summaryOf(lines)
        // Or while it was summed up.
        if (lastPosted()?.id != last?.id) return
        transcriptMessages(lines, summary).forEach { content ->
            room.sendRaw("m.room.message", content.toString())
                .onFailure {
                    Timber.w(it, "Couldn't post the call transcript")
                    tellWhy(it)
                }
        }
    }

    /**
     * The user wants a summary, but the one who posted the transcript doesn't use them: then it follows as a reply,
     * from the first one of those who want it.
     */
    private suspend fun sumUpLater(leftAt: Long) {
        if (!wantsSummary()) return
        val since = maxOf(lastPosted()?.time ?: 0L, leftAt - MAX_CALL_MS)
        val posted = withTimeoutOrNull(WATCH_AFTER_LEAVING) {
            var found: RoomEvent? = null
            while (found == null) {
                delay(5.seconds)
                found = room.cachedEvents("m.room.message").firstOrNull { it.time > since && it.content.has(CALL_TRANSCRIPT_OF_KEY) }
            }
            found
        } ?: return
        val hasSummary = posted.content.optJSONObject(CALL_TRANSCRIPT_OF_KEY)?.has("summary") == true
        val mine = room.sessionId.value
        if (posted.sender == mine || hasSummary) return
        val isForOther = room.cachedEvents(CALL_TRANSCRIPT_TYPE)
            .any { it.time > since && it.content.optBoolean("summary") && it.sender < mine }
        if (isForOther) return
        val summary = summaryOf(sharedLines(since)) ?: return
        val heading = "📝 Summary of the call"
        val content = JSONObject()
            .put("msgtype", "m.text")
            .put("body", "$heading\n\n$summary")
            .put("format", "org.matrix.custom.html")
            .put("formatted_body", "<b>$heading</b><br><br>${summary.toHtml()}")
            .put("m.relates_to", JSONObject().put("m.in_reply_to", JSONObject().put("event_id", posted.id)))
        room.sendRaw("m.room.message", content.toString())
            .onFailure { Timber.w(it, "Couldn't post the summary of the call") }
    }
}

/** The messages with a call's transcript: one, or several when it's long, the summary in the first. */
internal fun transcriptMessages(lines: List<CallLine>, summary: String?): List<JSONObject> {
    val from = lines.first().start
    val to = lines.maxOf { it.end }
    val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT)
    val title = "📝 Call transcript, ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(from))} " +
        "${timeFormat.format(Date(from))}–${timeFormat.format(Date(to))}"
    val chunks = mutableListOf(mutableListOf<String>())
    var size = 0
    for (line in lines) {
        val text = "[${timeFormat.format(Date(line.start))}] ${line.name}: ${line.text}"
        if (size + text.length > MAX_MESSAGE_CHARS && chunks.last().isNotEmpty()) {
            chunks.add(mutableListOf())
            size = 0
        }
        chunks.last().add(text)
        size += text.length + 1
    }
    return chunks.mapIndexed { i, chunk ->
        val first = summary?.takeIf { i == 0 }
        val heading = if (chunks.size > 1) "$title (${i + 1}/${chunks.size})" else title
        val html = listOfNotNull("<b>${heading.toHtml()}</b>", first?.toHtml(), chunk.joinToString("<br>") { it.toHtml() })
        JSONObject()
            .put("msgtype", "m.text")
            .put("body", listOfNotNull(heading, first, chunk.joinToString("\n")).joinToString("\n\n"))
            .put("format", "org.matrix.custom.html")
            .put("formatted_body", html.joinToString("<br><br>"))
            .put(CALL_TRANSCRIPT_OF_KEY, JSONObject().put("from", from).put("to", to).apply { if (first != null) put("summary", first) })
    }
}

private fun String.toHtml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>")

/** An event of the room, as far as calls need it. */
internal class RoomEvent(val id: String, val sender: String, val time: Long, val content: JSONObject)

/** The room's latest events of a type, the oldest first. */
internal suspend fun JoinedRoom.cachedEvents(type: String): List<RoomEvent> = cachedEventsJson(type).getOrNull().orEmpty().mapNotNull { json ->
    val event = runCatchingExceptions { JSONObject(json) }.getOrNull() ?: return@mapNotNull null
    RoomEvent(
        id = event.optString("event_id"),
        sender = event.optString("sender"),
        time = event.optLong("origin_server_ts"),
        content = event.optJSONObject("content") ?: return@mapNotNull null,
    )
}
