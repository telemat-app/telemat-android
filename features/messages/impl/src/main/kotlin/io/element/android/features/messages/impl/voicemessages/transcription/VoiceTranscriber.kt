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
import io.element.android.features.preferences.impl.TelematSettings
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.transcript.KnownTranscripts
import io.element.android.libraries.matrix.api.transcript.TRANSCRIPT_KEY
import io.element.android.libraries.matrix.api.withAccessToken
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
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

/** The text of a voice message just sent, for the user to check before it's sent after it. */
sealed interface TranscriptDraft {
    data object Loading : TranscriptDraft
    data class Ready(val text: String) : TranscriptDraft
    data class Failed(val reason: String?) : TranscriptDraft
}

/** The transcriptions of the room's voice messages, for the timeline to show under them. */
val LocalVoiceTranscriptions = staticCompositionLocalOf<StateFlow<Map<EventId, Transcription>>?> { null }

/** Puts a transcription into the composer, as a reply to its voice or video message, to correct and send it. */
val LocalEditAndSendTranscript = staticCompositionLocalOf<((EventId, String) -> Unit)?> { null }

/** The transcriber of the room, for the timeline to transcribe voice messages as they're shown. */
val LocalVoiceTranscriber = staticCompositionLocalOf<VoiceTranscriber?> { null }

// Served by the homeserver's stt_proxy Synapse module, which passes the audio to a Whisper service next to it.
private const val TRANSCRIBE_PATH = "/_synapse/client/stt/transcribe"

// The texts the homeserver keeps of unencrypted rooms' messages: it transcribes them as they arrive.
private const val TRANSCRIPT_PATH = "/_synapse/client/stt/transcript"

/**
 * Turns voice and video messages into text with the homeserver's speech-to-text service, like Telegram's "Transcribe".
 *
 * Unencrypted rooms' media is on the server already, so the server's text is shown, or the media sent to it again.
 * An encrypted message's text is shared in the room as an encrypted `app.telemat.transcript` event referring to it,
 * so it's transcribed once for everyone; its audio is only sent to the server when the user turned on server
 * transcription (Settings), as the server works on it unencrypted. A forwarded message carries its text in itself.
 */
@SingleIn(RoomScope::class)
@Inject
class VoiceTranscriber(
    private val sessionId: SessionId,
    private val sessionStore: SessionStore,
    private val mediaLoader: MatrixMediaLoader,
    private val dispatchers: CoroutineDispatchers,
    private val homeserverTokens: HomeserverTokens,
    private val room: JoinedRoom,
    private val client: MatrixClient,
    private val appPreferencesStore: AppPreferencesStore,
    okHttpClient: OkHttpClient,
) {
    // Transcribing a long message on a busy GPU can take a while.
    private val httpClient = okHttpClient.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
    private val transcriptions = MutableStateFlow<Map<EventId, Transcription>>(emptyMap())
    val transcriptionsFlow: StateFlow<Map<EventId, Transcription>> = transcriptions.asStateFlow()

    /** A transcription waiting for the user to turn on server transcription, for the room screen to ask. */
    private val pendingConsent = MutableStateFlow<(suspend () -> Unit)?>(null)
    val pendingConsentFlow: StateFlow<(suspend () -> Unit)?> = pendingConsent.asStateFlow()

    private val autoRequested = java.util.Collections.synchronizedSet(HashSet<EventId>())

    private val draft = MutableStateFlow<TranscriptDraft?>(null)
    val draftFlow: StateFlow<TranscriptDraft?> = draft.asStateFlow()
    private var sendDraft: (suspend (String) -> Unit)? = null

    /**
     * Whether a voice or video message is followed by its text ("Send voice messages with text"): in an encrypted
     * room, the audio only goes to the server's speech-to-text with the user's leave.
     */
    suspend fun sendsTextAfterMessages(): Boolean =
        appPreferencesStore.getSendVoiceTranscriptFlow().first() && (!isEncrypted() || serverTranscriptionEnabled())

    /**
     * Transcribes a voice or video message just sent from a copy of its [file], which is deleted after, and shows the
     * text for the user to change, send or not ([answerDraft]). It's sent marked so the other side knows it's
     * machine-made.
     */
    suspend fun offerToSendText(file: File, mimeType: String, threadRootId: ThreadId?) {
        try {
            reviewBeforeSending(file, mimeType) { text -> sendText(text, threadRootId) }
        } finally {
            file.delete()
        }
    }

    private suspend fun sendText(text: String, threadRootId: ThreadId?) {
        // The body keeps the prefix for the other side; Telemat apps read the text from app.telemat.transcript_of
        // (telemat-server docs/FORMAT.md).
        val content = JSONObject()
            .put("msgtype", "m.text")
            .put("body", "Auto-transcription: $text")
            .put("app.telemat.transcript_of", JSONObject().put("text", text))
        threadRootId?.let { thread ->
            content.put(
                "m.relates_to",
                JSONObject()
                    .put("rel_type", "m.thread")
                    .put("event_id", thread.value)
                    .put("is_falling_back", true)
                    .put("m.in_reply_to", JSONObject().put("event_id", thread.value)),
            )
        }
        room.sendRaw("m.room.message", content.toString())
            .onFailure { Timber.e(it, "Failed to send the voice message's text") }
    }

    private suspend fun reviewBeforeSending(file: File, mimeType: String, send: suspend (String) -> Unit) {
        sendDraft = send
        draft.value = TranscriptDraft.Loading
        val result = transcribeFile(file, mimeType)
        // Cancelled while transcribing.
        if (draft.value != TranscriptDraft.Loading) return
        draft.value = result.fold(
            onSuccess = { text -> if (text.isBlank()) TranscriptDraft.Failed(null) else TranscriptDraft.Ready(text) },
            onFailure = { TranscriptDraft.Failed(it.message) },
        )
    }

    /** The user's answer to [draftFlow]: the text to send, or null to send nothing. */
    suspend fun answerDraft(text: String?) {
        val send = sendDraft
        draft.value = null
        sendDraft = null
        if (send != null && !text.isNullOrBlank()) send(text.trim())
    }

    private fun isEncrypted() = room.info().isEncrypted != false

    private suspend fun serverTranscriptionEnabled() = appPreferencesStore.getServerTranscriptionFlow().first()

    /**
     * Shows the text of a voice message as soon as it's shown, like Telegram Premium: the one it carries, the one the
     * server or the room already has, or a new one when the user allows it. Failures are left out, the message menu
     * can retry.
     */
    suspend fun autoTranscribe(eventId: EventId, mediaSource: MediaSource, mimeType: String, filename: String, shared: String? = null) {
        if (eventId in transcriptions.value || !autoRequested.add(eventId)) return
        val known = shared ?: if (isEncrypted()) sharedInRoom(eventId) else serverText(eventId)
        when {
            known != null -> done(eventId, known)
            !isEncrypted() || serverTranscriptionEnabled() -> transcribe(eventId, mediaSource, mimeType, filename, quiet = true)
        }
    }

    /** "Transcribe" in a message's menu: in an encrypted room, asks to turn on server transcription first. */
    suspend fun transcribeOnRequest(eventId: EventId, mediaSource: MediaSource, mimeType: String, filename: String) {
        if (isEncrypted() && !serverTranscriptionEnabled()) {
            sharedInRoom(eventId)?.let { text ->
                done(eventId, text)
                return
            }
            pendingConsent.value = { transcribe(eventId, mediaSource, mimeType, filename) }
            return
        }
        transcribe(eventId, mediaSource, mimeType, filename)
    }

    /** The user's answer to [pendingConsentFlow]: turning server transcription on runs what waited for it. */
    suspend fun answerConsent(allow: Boolean) {
        val pending = pendingConsent.value ?: return
        pendingConsent.value = null
        if (allow) {
            TelematSettings.setServerTranscription(client, appPreferencesStore, true)
            pending()
        }
    }

    /** The text of a voice message about to be sent, for sending it along. */
    suspend fun transcribeFile(file: File, mimeType: String): Result<String> = runCatching {
        post(file, mimeType, eventId = null).trim()
    }

    private suspend fun transcribe(eventId: EventId, mediaSource: MediaSource, mimeType: String, filename: String, quiet: Boolean = false) {
        if (transcriptions.value[eventId] is Transcription.Loading || transcriptions.value[eventId] is Transcription.Done) return
        Timber.i("Transcribing $eventId")
        transcriptions.update { it + (eventId to Transcription.Loading) }
        val encrypted = isEncrypted()
        val result = runCatching {
            mediaLoader.downloadMediaFile(mediaSource, mimeType, filename).getOrThrow().use { mediaFile ->
                // The server keeps the text of unencrypted messages, and returns it if it already has it.
                post(File(mediaFile.path()), mimeType, eventId.takeUnless { encrypted })
            }
        }
        result.onSuccess { text -> if (encrypted && text.isNotBlank()) share(eventId, text) }
        if (quiet && result.isFailure) {
            transcriptions.update { it - eventId }
            Timber.w(result.exceptionOrNull(), "Failed to transcribe voice message")
            return
        }
        result.fold(
            onSuccess = { done(eventId, it) },
            onFailure = { e -> transcriptions.update { it + (eventId to Transcription.Failed(e.message ?: e::class.java.simpleName)) } },
        )
        result.exceptionOrNull()?.let { Timber.w(it, "Failed to transcribe voice message") }
    }

    /** A message's text is known: shown under it, and taken along when it's forwarded. */
    private fun done(eventId: EventId, text: String) {
        KnownTranscripts.put(eventId, text)
        transcriptions.update { it + (eventId to Transcription.Done(text)) }
    }

    private suspend fun post(file: File, mimeType: String, eventId: EventId?): String {
        val session = sessionStore.getSession(sessionId.value) ?: error("No session")
        val (code, body) = homeserverTokens.withAccessToken(sessionId) { token ->
            withContext(dispatchers.io) {
                val request = Request.Builder()
                    .url(session.homeserverUrl.trimEnd('/') + TRANSCRIBE_PATH)
                    .header("Authorization", "Bearer $token")
                    .apply { if (eventId != null) header("X-Event-Id", eventId.value) }
                    .post(file.asRequestBody(mimeType.toMediaTypeOrNull()))
                    .build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        check(code in 200..299) { "HTTP $code: ${body.take(200)}" }
        return JSONObject(body).getString("text")
    }

    /** The text the server made of an unencrypted message, or null. */
    private suspend fun serverText(eventId: EventId): String? = runCatching {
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

    /** The text someone in the room already shared for this message, or null. */
    private suspend fun sharedInRoom(eventId: EventId): String? =
        room.referencesJson(eventId).getOrNull().orEmpty().firstNotNullOfOrNull { json ->
            runCatching {
                val event = JSONObject(json)
                event.takeIf { it.optString("type") == TRANSCRIPT_KEY }?.optJSONObject("content")?.optString("text")
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }

    /** Shares the text of an encrypted message with the room, encrypted, so nobody needs to send its audio again. */
    private suspend fun share(eventId: EventId, text: String) {
        val content = JSONObject()
            .put("text", text.trim())
            .put("m.relates_to", JSONObject().put("rel_type", "m.reference").put("event_id", eventId.value))
        room.sendRaw(TRANSCRIPT_KEY, content.toString())
            .onFailure { Timber.w(it, "Failed to share the text of $eventId") }
    }
}
