/*
 * Copyright (c) 2026 Telemat.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocalReadsTest {
    private val unread = aRoomSummary(numUnreadMessages = 3, isMarkedUnread = true, latestEvent = aRemoteLatestEvent(timestamp = 10))

    @Test
    fun `a room read here shows as read until a newer message`() = runTest {
        val sut = LocalReads(backgroundScope)
        sut.onSummaries(listOf(unread))
        sut.onRead(A_ROOM_ID)
        val read = listOf(unread).withReads(sut.reads.value).single()
        assertThat(read.info.numUnreadMessages).isEqualTo(0)
        assertThat(read.info.isMarkedUnread).isFalse()
        val newer = aRoomSummary(numUnreadMessages = 1, latestEvent = aRemoteLatestEvent(timestamp = 11))
        assertThat(listOf(newer).withReads(sut.reads.value)).containsExactly(newer)
    }

    @Test
    fun `the counts come back when the read is not confirmed or fails`() = runTest {
        val sut = LocalReads(backgroundScope)
        sut.onSummaries(listOf(unread))
        sut.onRead(A_ROOM_ID)
        sut.forget(A_ROOM_ID)
        assertThat(sut.reads.value).isEmpty()
        sut.onRead(A_ROOM_ID)
        testScheduler.runCurrent()
        advanceTimeBy(21_000)
        assertThat(listOf(unread).withReads(sut.reads.value)).containsExactly(unread)
    }
}
