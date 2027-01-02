/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import android.content.Context
import android.util.Base64
import android.widget.Toast
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import io.element.android.libraries.matrix.api.telemat.CallRecordingSetting
import io.element.android.libraries.matrix.api.telemat.TRANSCRIPTION_LANGUAGES
import io.element.android.libraries.matrix.api.telemat.shown
import io.element.android.libraries.mediaupload.api.MediaSenderRoomFactory
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

/** Tells the chat about a recording: on a notice when it starts, and as a hidden event of this type when it ends. */
internal const val CALL_RECORDING_TYPE = "app.telemat.call.recording"

private const val DEFAULT_MAX_UPLOAD = 50L * 1024 * 1024
private val BRIDGE_BOT = Regex("^@(?:own[0-9a-f]{10}_)?(telegram|whatsapp|signal|instagram|messenger)bot:")

/** What only the call's screen can do for its page. */
sealed interface CallRequest {
    data object StartScreenShare : CallRequest
    data object StopScreenShare : CallRequest

    /** @param otherName in a chat of two, who the other one is. */
    data class Invite(val otherName: String?) : CallRequest
}

/**
 * The app's half of the bar in calls (assets/telemat/call-tap.js, which runs in Element Call's page, the same as on the
 * web): tells it how the transcription and recordings are doing and how they're set up, and does what's asked for in
 * it. One per call; what's left to do after the call goes on without its screen.
 */
class CallTools(
    private val context: Context,
    private val client: MatrixClient,
    private val roomId: RoomId,
    private val mediaSenderFactory: MediaSenderRoomFactory,
    private val preferences: AppPreferencesStore,
    private val server: TelematServer,
    private val scope: CoroutineScope,
) {
    fun interface Factory {
        fun create(client: MatrixClient, roomId: RoomId): CallTools?
    }

    /** The settings as they are here: also those changed in the call that aren't saved yet. */
    private val settings = MutableStateFlow(client.telemat.settings.flow.value)
    private val saving = Channel<suspend () -> Result<Unit>>(Channel.UNLIMITED)
    private val unsaved = AtomicInteger()

    // The page's messages one after another: what it records comes in many pieces.
    private val work = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val notes = Channel<String>(Channel.UNLIMITED)
    private val requestChannel = Channel<CallRequest>(Channel.UNLIMITED)
    private val screen = MutableSharedFlow<ByteArray>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val announcing = Mutex()

    // What goes on after the call: files on their way, and what the chat is told.
    private val leftToDo = mutableListOf<Job>()

    @Volatile private var progress = TranscriptionProgress()
    @Volatile private var isTranscribing = false
    @Volatile private var recorders = emptyList<String>()
    @Volatile private var canInvite = false
    @Volatile private var maxUpload = DEFAULT_MAX_UPLOAD
    @Volatile private var assistantLanguages = emptyList<String>()
    @Volatile private var hasLeft = false
    private var inCall: Job? = null
    @Volatile private var room: JoinedRoom? = null
    @Volatile private var transcriber: CallTranscriber? = null
    private var files: CallFiles? = null
    private var recording: CallRecording? = null

    val requests: Flow<CallRequest> = requestChannel.receiveAsFlow()

    /** Pictures of the screen being shared, as JPEG. */
    val screenFrames: SharedFlow<ByteArray> = screen.asSharedFlow()

    /** What to tell the page: how things are, every second and on changes, as it can load at any time, and notes. */
    val toPage: Flow<String> = merge(
        notes.receiveAsFlow(),
        flow {
            while (true) {
                emit(state().toString())
                withTimeoutOrNull(1.seconds) { changed.first() }
            }
        },
    )

    /** On joining the call. */
    fun start() {
        if (inCall != null) return
        scope.launch { for (action in saving) save(action) }
        inCall = scope.launch(Dispatchers.Default) {
            launch {
                client.telemat.settings.flow.collect {
                    if (unsaved.get() == 0) settings.value = it
                    changed.tryEmit(Unit)
                }
            }
            launch { preferences.getServerTranscriptionFlow().collect { onTranscriptionSetting(it) } }
            launch { loadAssistant() }
            launch { client.getMaxFileUploadSize().onSuccess { maxUpload = it } }
            val room = client.getJoinedRoom(roomId) ?: return@launch
            this@CallTools.room = room
            files = CallFiles(context, client, mediaSenderFactory, room, ::tell).also { files -> launch { files.rescue() } }
            transcriber = CallTranscriber(room, server, scope, ::wantsSummary, { assistantLanguages }, ::tell) { changed.tryEmit(Unit) }.also { it.start() }
            launch { for (action in work) runCatchingExceptions { action() }.onFailure { Timber.w(it, "A message of the call's page failed") } }
            canInvite = room.info().creators.none { BRIDGE_BOT.containsMatchIn(it.value) } &&
                room.roomPermissions().getOrNull()?.use { it.canOwnUserInvite() } == true
            // The app was closed while it recorded an earlier call: the others would be told it still does.
            if (openRecordings(room).any { it.isThisDevice() }) work.trySend { if (recording == null) announce(room, isStarted = false) }
            while (isActive) {
                transcriber?.let { progress = it.progress() }
                recorders = recorders(room)
                changed.tryEmit(Unit)
                delay(2.seconds)
            }
        }
    }

    /** On leaving it, also when its page is gone before it could say that the recording ended. */
    fun onLeft() {
        if (hasLeft) return
        hasLeft = true
        val inCall = inCall ?: return
        scope.launch(Dispatchers.Default) {
            delay(1.5.seconds)
            val isDone = Job()
            work.trySend {
                finishRecording()
                isDone.complete()
            }
            if (room != null) isDone.join()
            work.close()
            saving.close()
            inCall.cancel()
            transcriber?.finish()
            synchronized(leftToDo) { leftToDo.toList() }.forEach { it.join() }
            room?.destroy()
        }
    }

    /** An utterance of the user, from Element Call's page, as base64 WAV. */
    fun onSegment(base64: String, start: Long, end: Long) {
        // Only with the user's leave.
        if (!isTranscribing) return
        transcriber?.onAudio(Base64.decode(base64, Base64.DEFAULT), start, end)
    }

    /** A message of Element Call's page, with its binary part as base64, if it has one. */
    fun onMessage(json: String, base64: String) {
        val message = runCatchingExceptions { JSONObject(json) }.getOrNull() ?: return
        when (message.optString("telemat")) {
            "call-set" -> runCatchingExceptions { onSetting(message.getString("key"), message.get("value")) }
                .onFailure { Timber.w(it, "A setting that isn't as expected") }
            "call-recording" -> {
                val data = if (base64.isEmpty()) null else Base64.decode(base64, Base64.DEFAULT)
                work.trySend { onRecording(message, data) }
            }
            "call-screenshot" -> {
                val jpeg = Base64.decode(base64, Base64.DEFAULT)
                work.trySend { deliver { it.deliverScreenshot(jpeg, toChat = message.optString("to") != "device") } }
            }
            "call-invite" -> scope.launch {
                val other = room?.takeIf { it.isDm() }?.getDirectRoomMember()
                requestChannel.trySend(CallRequest.Invite(other?.let { it.displayName ?: it.userId.shown }))
            }
            "call-screen" -> requestChannel.trySend(if (message.optString("event") == "start") CallRequest.StartScreenShare else CallRequest.StopScreenShare)
        }
    }

    fun onScreenFrame(jpeg: ByteArray) {
        screen.tryEmit(jpeg)
    }

    /** The user said no to sharing the screen, or ended it outside the call. */
    fun onScreenShareEnded(note: String? = null) {
        notes.trySend(JSONObject().put("telemat", "call-screen").put("state", "ended").toString())
        note?.let(::tell)
    }

    // ---- How things are

    private fun state(): JSONObject {
        val now = settings.value
        val progress = progress
        return JSONObject()
            .put("telemat", "call-state")
            .put("transcription", isTranscribing)
            .put("languages", JSONArray(now.transcriptionLanguages))
            .put("languageNames", JSONArray(TRANSCRIPTION_LANGUAGES.map { (code, name) -> JSONArray(listOf(code, name)) }))
            .put("summary", if (assistantLanguages.isEmpty()) JSONObject.NULL else wantsSummary())
            // Agreeing to translations isn't agreeing to this.
            .put("summaryAsk", now.serverAssistant != true || now.callSummary == null)
            .put(
                "lines",
                JSONArray(progress.lines.map { JSONObject().put("start", it.start).put("end", it.end).put("text", it.text).put("name", it.name) }),
            )
            .put("pending", progress.pending)
            .put("failed", progress.hasFailed)
            .put("recording", (now.callRecording ?: CallRecordingSetting()).toJson().put("known", now.callRecording != null))
            .put("recorders", JSONArray(recorders))
            .put("maxUpload", maxUpload)
            .put("canInvite", canInvite)
    }

    private fun CallRecordingSetting.toJson() = JSONObject().put("picture", withPicture).put("to", if (toChat) "chat" else "device")

    /** Whether the user's calls are summed up: only once they turned it on, and for as long as the server may help. */
    private fun wantsSummary(): Boolean = settings.value.let { it.serverAssistant == true && it.callSummary == true }

    private suspend fun loadAssistant() {
        repeat(5) { attempt ->
            runCatchingExceptions { server.assistantLanguages() }
                .onSuccess {
                    assistantLanguages = it
                    return
                }
                // It answered, if only that it has none.
                .onFailure { if (it is IllegalStateException) return }
            delay(3.seconds * (attempt + 1))
        }
    }

    /** Shows a note in the call, or once it's over, on the screen. */
    private fun tell(text: String) {
        if (hasLeft) {
            scope.launch(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        } else {
            notes.trySend(JSONObject().put("telemat", "call-note").put("text", text).toString())
        }
    }

    // ---- Settings

    /** Until the last change is saved, the page is shown what was picked, not what the account still has. */
    private suspend fun save(save: suspend () -> Result<Unit>) {
        save().onFailure {
            Timber.w(it, "Couldn't save the call's settings")
            tell("Couldn't save the setting")
        }
        if (unsaved.decrementAndGet() == 0) settings.value = client.telemat.settings.flow.value
        changed.tryEmit(Unit)
    }

    private fun change(edit: (AccountSettingsValues) -> AccountSettingsValues, save: suspend () -> Result<Unit>) {
        unsaved.incrementAndGet()
        settings.update(edit)
        saving.trySend(save)
        changed.tryEmit(Unit)
    }

    private fun onTranscriptionSetting(isOn: Boolean) {
        isTranscribing = isOn
        changed.tryEmit(Unit)
    }

    private fun onSetting(key: String, value: Any) {
        val account = client.telemat.settings
        when (key) {
            "server_transcription" -> {
                val isOn = value == true
                onTranscriptionSetting(isOn)
                scope.launch {
                    preferences.setServerTranscription(isOn)
                    // Voice messages can't be sent with their text without it.
                    if (!isOn) preferences.setSendVoiceTranscript(false)
                }
                change({ it.copy(serverTranscription = isOn) }) { account.setServerTranscription(isOn) }
            }
            "server_assistant" -> change({ it.copy(serverAssistant = value == true) }) { account.setServerAssistant(value == true) }
            "call_summary" -> change({ it.copy(callSummary = value == true) }) { account.setCallSummary(value == true) }
            "call_recording" -> {
                val setting = (value as JSONObject).toRecordingOptions().let { CallRecordingSetting(it.withPicture, it.toChat) }
                change({ it.copy(callRecording = setting) }) { account.setCallRecording(setting) }
            }
            "transcription_languages" -> {
                val languages = (value as JSONArray).let { array -> List(array.length()) { array.getString(it) } }
                change({ it.copy(transcriptionLanguages = languages) }) {
                    account.setTranscriptionLanguages(languages, account.load().transcriptionExcluded)
                }
            }
        }
    }

    // ---- Recordings

    private suspend fun onRecording(message: JSONObject, data: ByteArray?) {
        val room = room ?: return
        when (message.optString("event")) {
            "start" -> {
                // Of a page that went away without ending it.
                finishRecording()
                recording = files?.newRecording(message.getString("mime"), message.toRecordingOptions())
                announce(room, isStarted = true)
            }
            "data" -> if (data != null) recording?.add(message.getInt("part"), data)
            "part" -> {
                val part = message.getInt("part")
                recording?.setDuration(part, message.optDouble("duration").toLong())
                recording?.take(part)?.let { recorded -> deliver { it.deliver(recorded) } }
            }
            "stop" -> finishRecording()
            "cancel" -> recording?.let {
                recording = null
                it.delete()
                announce(room, isStarted = false)
            }
        }
    }

    private fun finishRecording() {
        val done = recording ?: return
        recording = null
        room?.let { announce(it, isStarted = false) }
        done.takeAll().forEach { recorded -> deliver { it.deliver(recorded) } }
    }

    private fun deliver(action: suspend (CallFiles) -> Unit) {
        val files = files ?: return
        launchToFinish { action(files) }
    }

    private fun launchToFinish(action: suspend () -> Unit) {
        val job = scope.launch { action() }
        synchronized(leftToDo) { leftToDo.add(job) }
    }

    /** Tells the chat, one thing after another, so it never ends up with "started" last. */
    private fun announce(room: JoinedRoom, isStarted: Boolean) = launchToFinish {
        announcing.withLock {
            val content = JSONObject().put("state", if (isStarted) "started" else "stopped").put("device_id", client.deviceId.value)
            if (isStarted) {
                val name = room.userDisplayName(client.sessionId).getOrNull() ?: client.sessionId.value
                val message = JSONObject()
                    .put("msgtype", "m.notice")
                    .put("body", "🔴 $name started recording the call")
                    .put(CALL_RECORDING_TYPE, content)
                room.sendRaw("m.room.message", message.toString())
            } else {
                room.sendRaw(CALL_RECORDING_TYPE, content.toString())
            }.onFailure { Timber.w(it, "Couldn't tell the chat about the recording") }
        }
    }

    private data class OpenRecording(val userId: String, val deviceId: String)

    private fun OpenRecording.isThisDevice() = userId == client.sessionId.value && deviceId == client.deviceId.value

    /** The devices that said they record, and not yet that they stopped. */
    private suspend fun openRecordings(room: JoinedRoom): Set<OpenRecording> {
        val started = room.cachedEvents("m.room.message").mapNotNull { event ->
            event.content.optJSONObject(CALL_RECORDING_TYPE)?.let { event to it }
        }
        if (started.isEmpty()) return emptySet()
        val stopped = room.cachedEvents(CALL_RECORDING_TYPE).map { it to it.content }
        val open = mutableSetOf<OpenRecording>()
        (started + stopped).sortedBy { (event, _) -> event.time }.forEach { (event, content) ->
            val item = OpenRecording(event.sender, content.optString("device_id"))
            if (content.optString("state") == "started") open.add(item) else open.remove(item)
        }
        return open
    }

    /** Who else records the call, by name. */
    private suspend fun recorders(room: JoinedRoom): List<String> {
        // Those not in the call left it without saying so: their app was closed.
        val participants = room.info().activeRoomCallParticipants.map { it.value }.toSet()
        return openRecordings(room)
            .filter { !it.isThisDevice() && it.userId in participants }
            .map { room.userDisplayName(UserId(it.userId)).getOrNull() ?: it.userId }
            .distinct()
    }
}

@ContributesBinding(AppScope::class)
class DefaultCallToolsFactory(
    @ApplicationContext private val context: Context,
    private val mediaSenderFactory: MediaSenderRoomFactory,
    private val preferences: AppPreferencesStore,
    private val homeserverTokens: HomeserverTokens,
    private val okHttpClient: OkHttpClient,
    @AppCoroutineScope private val scope: CoroutineScope,
) : CallTools.Factory {
    override fun create(client: MatrixClient, roomId: RoomId) = CallTools(
        context = context,
        client = client,
        roomId = roomId,
        mediaSenderFactory = mediaSenderFactory,
        preferences = preferences,
        server = TelematServer(client, homeserverTokens, okHttpClient),
        scope = scope,
    )
}
