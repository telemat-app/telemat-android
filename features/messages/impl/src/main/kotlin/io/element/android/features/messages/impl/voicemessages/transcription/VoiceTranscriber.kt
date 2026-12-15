/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.transcription

import androidx.compose.runtime.staticCompositionLocalOf
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.withAccessToken
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface Transcription {
    data object Loading : Transcription
    data class Done(val text: String) : Transcription
    // The reason, shown to help tell a server problem from a network one.
    data class Failed(val reason: String) : Transcription
}

/** The transcriptions of the room's voice messages, for the timeline to show under them. */
val LocalVoiceTranscriptions = staticCompositionLocalOf<StateFlow<Map<EventId, Transcription>>?> { null }

/** The transcriber of the room, for the timeline to transcribe voice messages as they're shown. */
val LocalVoiceTranscriber = staticCompositionLocalOf<VoiceTranscriber?> { null }

// Served by the homeserver's stt_proxy Synapse module, which passes the audio to a Whisper service next to it.
private const val TRANSCRIBE_PATH = "/_synapse/client/stt/transcribe"

// The texts the homeserver keeps: it transcribes new voice messages of unencrypted rooms as they arrive, and keeps
// the ones clients transcribed, so each message is only transcribed once.
private const val TRANSCRIPT_PATH = "/_synapse/client/stt/transcript"

/**
 * Turns voice and video messages into text with the homeserver's speech-to-text service, like Telegram's "Transcribe".
 *
 * Only the server's users can use it: the audio, decrypted here when the room is encrypted, doesn't leave the
 * server's own infrastructure.
 */
@SingleIn(RoomScope::class)
@Inject
class VoiceTranscriber(
    private val sessionId: SessionId,
    private val sessionStore: SessionStore,
    private val mediaLoader: MatrixMediaLoader,
    private val dispatchers: CoroutineDispatchers,
    private val homeserverTokens: HomeserverTokens,
    okHttpClient: OkHttpClient,
) {
    // Transcribing a long message on a busy GPU can take a while.
    private val httpClient = okHttpClient.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
    private val transcriptions = MutableStateFlow<Map<EventId, Transcription>>(emptyMap())
    val transcriptionsFlow: StateFlow<Map<EventId, Transcription>> = transcriptions.asStateFlow()

    /**
     * Shows the text of a voice message as soon as it's shown, like Telegram Premium: the one the homeserver keeps,
     * or a new transcription, which the homeserver then keeps. Failures are left out, the message menu can retry.
     */
    suspend fun autoTranscribe(eventId: EventId, mediaSource: MediaSource, mimeType: String, filename: String) {
        if (eventId in transcriptions.value || !autoRequested.add(eventId)) return
        val cached = runCatching {
            val session = sessionStore.getSession(sessionId.value) ?: error("No session")
            homeserverTokens.withAccessToken(sessionId) { token ->
                withContext(dispatchers.io) {
                    val request = Request.Builder()
                        .url(session.homeserverUrl.trimEnd('/') + TRANSCRIPT_PATH + "?event_id=" + URLEncoder.encode(eventId.value, "UTF-8"))
                        .header("Authorization", "Bearer $token")
                        .build()
                    httpClient.newCall(request).execute().use { response ->
                        response.code to if (response.isSuccessful) JSONObject(response.body.string()).getString("text") else null
                    }
                }
            }.second
        }.getOrNull()
        if (cached != null) {
            transcriptions.update { it + (eventId to Transcription.Done(cached)) }
        } else {
            transcribe(eventId, mediaSource, mimeType, filename, quiet = true)
        }
    }

    private val autoRequested = java.util.Collections.synchronizedSet(HashSet<EventId>())

    /** The text of a voice message about to be sent, for sending it along. */
    suspend fun transcribeFile(file: File, mimeType: String): Result<String> = runCatching {
        val session = sessionStore.getSession(sessionId.value) ?: error("No session")
        homeserverTokens.withAccessToken(sessionId) { token ->
            withContext(dispatchers.io) {
                val request = Request.Builder()
                    .url(session.homeserverUrl.trimEnd('/') + TRANSCRIBE_PATH)
                    .header("Authorization", "Bearer $token")
                    .post(file.asRequestBody(mimeType.toMediaTypeOrNull()))
                    .build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }.let { (code, body) ->
            check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
            JSONObject(body).getString("text").trim()
        }
    }

    suspend fun transcribe(eventId: EventId, mediaSource: MediaSource, mimeType: String, filename: String, quiet: Boolean = false) {
        if (transcriptions.value[eventId] is Transcription.Loading || transcriptions.value[eventId] is Transcription.Done) return
        Timber.i("Transcribing $eventId")
        transcriptions.update { it + (eventId to Transcription.Loading) }
        val result = runCatching {
            val session = sessionStore.getSession(sessionId.value) ?: error("No session")
            mediaLoader.downloadMediaFile(mediaSource, mimeType, filename).getOrThrow().use { mediaFile ->
                homeserverTokens.withAccessToken(sessionId) { token ->
                    withContext(dispatchers.io) {
                        val request = Request.Builder()
                            .url(session.homeserverUrl.trimEnd('/') + TRANSCRIBE_PATH)
                            .header("Authorization", "Bearer $token")
                            // The homeserver keeps the text for the message, and returns it if it already has it.
                            .header("X-Event-Id", eventId.value)
                            .post(File(mediaFile.path()).asRequestBody(mimeType.toMediaTypeOrNull()))
                            .build()
                        httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
                    }
                }.let { (code, body) ->
                    check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
                    JSONObject(body).getString("text")
                }
            }
        }
        if (quiet && result.isFailure) {
            transcriptions.update { it - eventId }
            Timber.w(result.exceptionOrNull(), "Failed to transcribe voice message")
            return
        }
        transcriptions.update { map ->
            map + (eventId to result.fold(onSuccess = { Transcription.Done(it) }, onFailure = { Transcription.Failed(it.message ?: it::class.java.simpleName) }))
        }
        result.exceptionOrNull()?.let { Timber.w(it, "Failed to transcribe voice message") }
    }
}
