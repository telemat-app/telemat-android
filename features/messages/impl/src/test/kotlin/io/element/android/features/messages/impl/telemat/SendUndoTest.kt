/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.matrix.api.core.TransactionId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.telemat.FakeAccountDataStore
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import io.element.android.tests.testutils.lambda.lambdaRecorder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SendUndoTest {
    private val id = TransactionId("t")
    private val items = MutableStateFlow<List<MatrixTimelineItem>>(emptyList())
    private val queue = mutableListOf<Boolean>()
    private val allQueues = mutableListOf<Boolean>()
    private val timeline = FakeTimeline(timelineItems = items, cancelSendResult = { Result.success(Unit) })

    private fun TestScope.undo(
        setting: String,
        reopened: FakeJoinedRoom? = null,
        setQueue: (Boolean) -> Unit = { queue += it },
    ) = SendUndo(
        client = FakeMatrixClient(
            sessionCoroutineScope = backgroundScope,
            accountDataStore = FakeAccountDataStore(mutableMapOf("app.telemat.settings" to """{"undo_send":"$setting"}""")),
        ).apply {
            setAllSendQueuesEnabledLambda = lambdaRecorder { enabled -> allQueues += enabled }
            reopened?.let { givenGetRoomResult(it.roomId, it) }
        },
        room = FakeJoinedRoom(setSendQueueEnabledResult = setQueue),
        snackbarDispatcher = SnackbarDispatcher(),
    )

    private fun echo() {
        items.value = listOf(
            MatrixTimelineItem.Event(UniqueId("1"), anEventTimelineItem(transactionId = id, isOwn = true, isRemote = false, localSendState = null))
        )
    }

    @Test
    fun `a message waits, then goes`() = runTest {
        val undo = undo("all")
        var sent = 0
        undo.send(timeline, putBack = {}, onSent = { sent++ }) { echo(); Result.success(Unit) }
        assertThat(undo.held.value).isEqualTo(id)
        assertThat(queue).containsExactly(false)
        advanceTimeBy(4_500)
        assertThat(queue).containsExactly(false)
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(undo.held.value).isNull()
        assertThat(queue).containsExactly(false, true).inOrder()
        assertThat(sent).isEqualTo(1)
    }

    @Test
    fun `a message taken back is put back and never sent`() = runTest {
        val undo = undo("all")
        var sent = 0
        var back = 0
        undo.send(timeline, putBack = { back++ }, onSent = { sent++ }) { echo(); Result.success(Unit) }
        undo.undo()
        advanceTimeBy(100)
        assertThat(back).isEqualTo(1)
        assertThat(sent).isEqualTo(0)
        assertThat(undo.held.value).isNull()
        assertThat(queue).containsExactly(false, true).inOrder()
    }

    @Test
    fun `a message goes even if its chat was closed meanwhile`() = runTest {
        var isClosed = false
        val undo = undo("all", setQueue = { if (isClosed) error("closed") else queue += it })
        undo.send(timeline, putBack = {}) { echo(); Result.success(Unit) }
        isClosed = true
        undo.release()
        advanceTimeBy(100)
        assertThat(undo.held.value).isNull()
        assertThat(allQueues).containsExactly(true)
    }

    @Test
    fun `a message being sent isn't lost when the message box is gone`() = runTest {
        val undo = undo("all")
        var sent = 0
        val messageBox = launch {
            undo.send(timeline, putBack = {}) {
                delay(1_000)
                sent++
                echo()
                Result.success(Unit)
            }
        }
        advanceTimeBy(100)
        messageBox.cancel()
        advanceTimeBy(7_000)
        assertThat(sent).isEqualTo(1)
        assertThat(queue).containsExactly(false, true).inOrder()
    }

    @Test
    fun `a message of a closed chat is sent by opening it again`() = runTest {
        val opened = FakeTimeline(timelineItems = items)
        val undo = undo("all", reopened = FakeJoinedRoom(liveTimeline = opened))
        val tried = mutableListOf<Timeline>()
        undo.send(timeline, putBack = {}) {
            tried += this
            if (this === timeline) Result.failure(IllegalStateException("closed")) else Result.success(Unit)
        }
        assertThat(tried).containsExactly(timeline, opened).inOrder()
        assertThat(undo.held.value).isNull()
        assertThat(queue).containsExactly(false, true).inOrder()
    }

    @Test
    fun `nothing waits when it's off or the chat isn't bridged`() = runTest {
        for (setting in listOf("off", "bridged")) {
            val undo = undo(setting)
            undo.send(timeline, putBack = {}) { echo(); Result.success(Unit) }
            assertThat(undo.held.value).isNull()
        }
        assertThat(queue).isEmpty()
    }
}
