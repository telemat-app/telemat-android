/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.draft

import android.content.Context
import androidx.core.content.edit
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.draft.DraftSync
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Shared with Telemat for the web (telemat/draftSync.ts): `{"room_id": ..., "text": ..., "ts": ...}`. */
private const val DRAFT_TYPE = "org.interferolog.draft"

// How long after the last change a draft is sent, so typing doesn't send every letter.
private const val SEND_DELAY_MILLIS = 1_200L

private val WHITESPACE = Regex("\\s+")

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultDraftSync(
    @ApplicationContext context: Context,
    private val client: MatrixClient,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : DraftSync {
    private val started = AtomicBoolean(false)
    private val lastText = ConcurrentHashMap<RoomId, String>()
    private val lastTs = ConcurrentHashMap<RoomId, Long>()
    private val pending = ConcurrentHashMap<RoomId, Job>()
    private val remote = MutableSharedFlow<Pair<RoomId, DraftSync.RemoteDraft>>(extraBufferCapacity = 16)

    // Only when each was written: the texts are in the SDK's store, which is encrypted.
    private val times = context.getSharedPreferences("telemat_drafts_${client.sessionId.value.filter(Char::isLetterOrDigit)}", Context.MODE_PRIVATE)
    private val _unsent = MutableStateFlow<Map<RoomId, DraftSync.UnsentDraft>>(emptyMap())
    override val unsent: StateFlow<Map<RoomId, DraftSync.UnsentDraft>> = _unsent

    override fun settle(roomId: RoomId, text: String) = settle(roomId, text, System.currentTimeMillis())

    private fun settle(roomId: RoomId, text: String, at: Long) {
        val line = text.replace(WHITESPACE, " ").trim()
        // One that was only looked at keeps its place.
        if (_unsent.value[roomId]?.text.orEmpty() == line) return
        _unsent.update { if (line.isEmpty()) it - roomId else it + (roomId to DraftSync.UnsentDraft(line, at)) }
        times.edit { if (line.isEmpty()) remove(roomId.value) else putLong(roomId.value, at) }
    }

    private suspend fun loadUnsent() {
        times.all.forEach { (id, at) ->
            val roomId = RoomId(id)
            val text = client.getRoom(roomId)?.use { it.loadComposerDraft(null).getOrNull()?.plainText }.orEmpty()
            settle(roomId, text, at as? Long ?: return@forEach)
        }
    }

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        sessionCoroutineScope.launch {
            runCatching { loadUnsent() }.onFailure { Timber.w(it, "Couldn't load the drafts") }
        }
        sessionCoroutineScope.launch {
            client.ownDeviceMessagesFlow(DRAFT_TYPE).collect { json ->
                runCatching { receive(JSONObject(json)) }.onFailure { Timber.w(it, "Couldn't take in a draft") }
            }
        }
    }

    private suspend fun receive(json: JSONObject) {
        val roomId = RoomId(json.getString("room_id"))
        val text = json.optString("text")
        val ts = json.optLong("ts")
        if (ts <= (lastTs[roomId] ?: 0L)) return
        lastTs[roomId] = ts
        val previous = lastText.put(roomId, text).orEmpty()
        pending.remove(roomId)?.cancel()
        // Kept as the room's draft, for when it's opened.
        client.getRoom(roomId)?.use { room ->
            if (text.isBlank()) {
                room.clearComposerDraft(null)
            } else {
                room.saveComposerDraft(ComposerDraft(plainText = text, htmlText = null, draftType = ComposerDraftType.NewMessage), null)
            }
        }
        settle(roomId, text, ts)
        remote.emit(roomId to DraftSync.RemoteDraft(previous, text))
    }

    override fun noteText(roomId: RoomId, text: String) {
        lastText.putIfAbsent(roomId, text)
    }

    override fun publish(roomId: RoomId, text: String) {
        if (lastText[roomId] == text) return
        lastText[roomId] = text
        pending.remove(roomId)?.cancel()
        pending[roomId] = sessionCoroutineScope.launch {
            delay(SEND_DELAY_MILLIS)
            val ts = System.currentTimeMillis()
            lastTs[roomId] = ts
            val content = JSONObject().put("room_id", roomId.value).put("text", text).put("ts", ts)
            client.sendToOwnDevices(DRAFT_TYPE, content.toString())
                .onFailure { Timber.w(it, "Couldn't send the draft to the other devices") }
        }
    }

    override fun remoteDrafts(roomId: RoomId): Flow<DraftSync.RemoteDraft> =
        remote.filter { it.first == roomId }.map { it.second }
}
