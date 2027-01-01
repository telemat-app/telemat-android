/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.TransactionId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.UndoSend
import io.element.android.libraries.matrix.api.telemat.bridgeOf
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

private val HOLD = 5.seconds

// How long to wait for what the timeline and the server should do at once.
private val PATIENCE = 3.seconds

/**
 * Holds a message for some seconds before it goes, for the user to take it back. It's in the chat at once, as any other
 * that is being sent: the chat's send queue is stopped meanwhile. The next message, or leaving the chat, lets it go.
 */
@SingleIn(RoomScope::class)
@Inject
class SendUndo(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    private class Hold(val timeline: Timeline, val transactionId: TransactionId, val putBack: suspend () -> Unit, val onSent: () -> Unit)

    private val scope = client.sessionCoroutineScope
    private val changing = Mutex()
    private var hold: Hold? = null
    private var timer: Job? = null
    private val _held = MutableStateFlow<TransactionId?>(null)

    /** The message that can still be taken back. */
    val held: StateFlow<TransactionId?> = _held.asStateFlow()

    private suspend fun isOn(): Boolean = when (client.telemat.settings.load().undoSend) {
        UndoSend.Off -> false
        UndoSend.Bridged -> bridgeOf(room.info().creators) != null
        UndoSend.All -> true
    }

    /**
     * Sends a message with [send], held if the user wants that in this chat.
     *
     * @param putBack puts what was sent back in the message box, once it's taken back.
     * @param onSent called once it can't be taken back anymore.
     */
    suspend fun send(timeline: Timeline, putBack: suspend () -> Unit, onSent: () -> Unit = {}, send: suspend () -> Unit) = changing.withLock {
        if (!isOn()) {
            send()
            onSent()
            return@withLock
        }
        // The one before goes first, not to be stopped again with this one.
        releaseHeld()
        val before = timeline.beingSent().first()
        room.setSendQueueEnabled(false)
        try {
            send()
        } catch (e: Throwable) {
            letGo()
            throw e
        }
        val transactionId = withTimeoutOrNull(PATIENCE) {
            timeline.beingSent().mapNotNull { (it - before).lastOrNull() }.first()
        }
        if (transactionId == null) {
            letGo()
            onSent()
            return@withLock
        }
        hold = Hold(timeline, transactionId, putBack, onSent)
        _held.value = transactionId
        timer = scope.launch {
            // The queue may be started from elsewhere, e.g. when the network is back.
            withTimeoutOrNull(HOLD) { timeline.awaitSent(transactionId) }
            changing.withLock {
                if (hold?.transactionId == transactionId) {
                    // Letting go stops the timer, which is this very job.
                    timer = null
                    letGo()
                }
            }
        }
    }

    /** Takes the message back. */
    fun undo() {
        scope.launch {
            changing.withLock {
                val taken = hold ?: return@withLock
                val result = taken.timeline.cancelSend(taken.transactionId)
                letGo(isTaken = result.isSuccess)
                result
                    .onSuccess { taken.putBack() }
                    .onFailure {
                        Timber.w(it, "Failed to take a message back")
                        snackbarDispatcher.post(SnackbarMessage("It was already sent."))
                    }
            }
        }
    }

    /** Lets the message go at once, e.g. when the chat is left. */
    fun release() {
        if (hold == null) return
        scope.launch { changing.withLock { letGo() } }
    }

    /** Lets the message go, and waits until it's sent: what's sent next comes after it. */
    suspend fun releaseNow() = changing.withLock { releaseHeld() }

    private suspend fun releaseHeld() {
        val held = hold ?: return
        letGo()
        withTimeoutOrNull(PATIENCE) { held.timeline.awaitSent(held.transactionId) }
    }

    private suspend fun letGo(isTaken: Boolean = false) {
        if (!isTaken) hold?.onSent?.invoke()
        hold = null
        _held.value = null
        timer?.cancel()
        timer = null
        // Even if the chat is being left: nothing would be sent there otherwise.
        withContext(NonCancellable) {
            runCatching { room.setSendQueueEnabled(true) }.onFailure {
                // The room is closed already.
                Timber.w(it, "Failed to start the chat's send queue")
                client.setAllSendQueuesEnabled(true)
            }
        }
    }

    private fun Timeline.beingSent() = timelineItems.map { items ->
        items.mapNotNull { (it as? MatrixTimelineItem.Event)?.event?.takeIf { event -> event.isOwn && !event.isRemote }?.transactionId }
    }

    private suspend fun Timeline.awaitSent(transactionId: TransactionId) {
        timelineItems.first { items ->
            val event = items.firstNotNullOfOrNull { (it as? MatrixTimelineItem.Event)?.event?.takeIf { event -> event.transactionId == transactionId } }
            event == null || event.isRemote || event.localSendState is LocalEventSendState.Sent
        }
    }
}
