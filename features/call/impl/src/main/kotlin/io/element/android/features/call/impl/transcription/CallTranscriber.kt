/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.transcription

import android.util.Base64
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Hidden events with a participant's parts of a call: `{segments: [{start, end, text}]}`, times in ms. */
const val CALL_TRANSCRIPT_TYPE = "app.telemat.call.transcript"

/** The key of the message with a whole call's transcript: `{from, to}`. */
const val CALL_TRANSCRIPT_OF_KEY = "app.telemat.call.transcript_of"

private const val TRANSCRIBE_PATH = "/_synapse/client/stt/transcribe"
private val FLUSH_INTERVAL = 1.minutes

// How long a call can still be going on after the user left, for the last one to leave to post the transcript.
private val WATCH_AFTER_LEAVING = 15.minutes

// Parts of calls before this aren't part of the next one's transcript.
private const val MAX_CALL_MS = 12 * 3600_000L

// Room for the formatting, under the 64 KB limit of an event.
private const val MAX_MESSAGE_CHARS = 30_000

/**
 * Call transcripts, like Telemat for the web (telemat-server docs/FORMAT.md): the user's own voice, which Element Call's
 * page hands over (call-tap.js) while server transcription is on, goes to the homeserver's speech-to-text; the texts are
 * shared in the room as encrypted, hidden `app.telemat.call.transcript` events. Once the call is over, the last one to
 * leave posts the whole conversation, everyone's parts in order, as a message.
 */
class CallTranscriber(
    private val client: MatrixClient,
    private val roomId: RoomId,
    private val homeserverTokens: HomeserverTokens,
    okHttpClient: OkHttpClient,
    private val scope: CoroutineScope,
) {
    private data class Segment(val start: Long, val end: Long, val text: String)

    private data class Audio(val wav: ByteArray, val start: Long, val end: Long)

    private val httpClient = okHttpClient.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
    private val audio = Channel<Audio>(capacity = Channel.UNLIMITED)
    private val pending = mutableListOf<Segment>()
    private val lock = Mutex()
    private var worker: Job? = null
    private var flusher: Job? = null

    /** Starts taking the user's utterances, on joining the call. */
    fun start() {
        if (worker != null) return
        worker = scope.launch {
            for (item in audio) {
                runCatching { transcribe(item.wav) }
                    .onSuccess { text -> if (text.isNotBlank()) lock.withLock { pending.add(Segment(item.start, item.end, text)) } }
                    .onFailure { Timber.w(it, "Couldn't transcribe a part of the call") }
            }
        }
        flusher = scope.launch {
            while (isActive) {
                delay(FLUSH_INTERVAL)
                flush()
            }
        }
    }

    /** An utterance from Element Call's page, as base64 WAV. */
    fun onAudio(base64: String, start: Long, end: Long) {
        if (worker == null) return
        val wav = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull() ?: return
        audio.trySend(Audio(wav, start, end))
    }

    /** On leaving the call: the parts still being transcribed are shared, then the last one to leave posts it all. */
    fun onLeft() {
        if (worker == null) return
        val leftAt = System.currentTimeMillis()
        audio.close()
        flusher?.cancel()
        scope.launch {
            worker?.join()
            flush()
            val room = client.getJoinedRoom(roomId) ?: return@launch
            if (room.info().activeRoomCallParticipants.isEmpty()) {
                // Others' last parts may still be on their way.
                delay(5.seconds)
            } else {
                withTimeoutOrNull(WATCH_AFTER_LEAVING) {
                    room.roomInfoFlow.first { it.activeRoomCallParticipants.isEmpty() }
                } ?: return@launch
                // Not all at once, if several saw the call end.
                delay(Random.nextLong(2_000, 6_000))
            }
            postTranscript(room, leftAt)
        }
    }

    private suspend fun flush() {
        val segments = lock.withLock { pending.toList().also { pending.clear() } }
        if (segments.isEmpty()) return
        val content = JSONObject().put(
            "segments",
            JSONArray(segments.map { JSONObject().put("start", it.start).put("end", it.end).put("text", it.text) }),
        )
        val room = client.getJoinedRoom(roomId)
        val result = room?.sendRaw(CALL_TRANSCRIPT_TYPE, content.toString()) ?: Result.failure(IllegalStateException("Not in the room"))
        result.onFailure {
            Timber.w(it, "Couldn't share the call transcript")
            lock.withLock { pending.addAll(0, segments) }
        }
    }

    private suspend fun transcribe(wav: ByteArray): String {
        val (code, body) = homeserverTokens.withAccessToken(client.sessionId) { token ->
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(client.homeserverUrl.trimEnd('/') + TRANSCRIBE_PATH)
                    .header("Authorization", "Bearer $token")
                    .post(wav.toRequestBody("audio/wav".toMediaType()))
                    .build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
        return JSONObject(body).getString("text").trim()
    }

    private suspend fun postTranscript(room: JoinedRoom, leftAt: Long) {
        val messages = room.cachedEventsJson("m.room.message").getOrNull().orEmpty().mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
        val lastPosted = messages.lastOrNull { it.optJSONObject("content")?.has(CALL_TRANSCRIPT_OF_KEY) == true }
        val lastPostedTs = lastPosted?.optLong("origin_server_ts") ?: 0L
        // Someone else posted it already.
        if (lastPostedTs > leftAt - 60_000) return
        val since = maxOf(lastPostedTs, leftAt - MAX_CALL_MS)
        val parts = room.cachedEventsJson(CALL_TRANSCRIPT_TYPE).getOrNull().orEmpty()
            .mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
            .filter { it.optLong("origin_server_ts") > since }
        val names = mutableMapOf<String, String>()
        val lines = parts.flatMap { event ->
            val sender = event.optString("sender")
            val name = names.getOrPut(sender) { room.userDisplayName(UserId(sender)).getOrNull() ?: sender }
            val segments = event.optJSONObject("content")?.optJSONArray("segments") ?: JSONArray()
            (0 until segments.length()).mapNotNull { i ->
                segments.optJSONObject(i)?.let { s ->
                    s.optString("text").takeIf { it.isNotBlank() }?.let { Triple(s.optLong("start"), s.optLong("end"), "$name: $it") }
                }
            }
        }.sortedBy { it.first }
        if (lines.isEmpty()) return

        val from = lines.first().first
        val to = lines.maxOf { it.second }
        val timeFormat = DateFormat.getTimeInstance(DateFormat.SHORT)
        val title = "📝 Call transcript, ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(from))} " +
            "${timeFormat.format(Date(from))}–${timeFormat.format(Date(to))}"
        val texts = lines.map { (start, _, text) -> "[${timeFormat.format(Date(start))}] $text" }
        val chunks = mutableListOf(mutableListOf<String>())
        var size = 0
        for (text in texts) {
            if (size + text.length > MAX_MESSAGE_CHARS && chunks.last().isNotEmpty()) {
                chunks.add(mutableListOf())
                size = 0
            }
            chunks.last().add(text)
            size += text.length + 1
        }
        chunks.forEachIndexed { i, chunk ->
            val heading = if (chunks.size > 1) "$title (${i + 1}/${chunks.size})" else title
            val content = JSONObject()
                .put("msgtype", "m.text")
                .put("body", "$heading\n\n${chunk.joinToString("\n")}")
                .put("format", "org.matrix.custom.html")
                .put("formatted_body", "<b>${heading.escapeHtml()}</b><br><br>${chunk.joinToString("<br>") { it.escapeHtml() }}")
                .put(CALL_TRANSCRIPT_OF_KEY, JSONObject().put("from", from).put("to", to))
            room.sendRaw("m.room.message", content.toString())
                .onFailure { Timber.w(it, "Couldn't post the call transcript") }
        }
    }

    private fun String.escapeHtml() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
