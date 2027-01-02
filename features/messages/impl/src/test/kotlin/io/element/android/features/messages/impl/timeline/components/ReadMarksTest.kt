/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.components.receipt.aReadReceiptData
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemReadReceipts
import kotlinx.collections.immutable.toImmutableList
import org.junit.Test

class ReadMarksTest {
    private fun message(time: Long, vararg readers: Int): TimelineItem.Event = aTimelineItemEvent(isMine = true).copy(
        sentTimeMillis = time,
        readReceiptState = TimelineItemReadReceipts(readers.map { aReadReceiptData(it) }.toImmutableList()),
    )

    @Test
    fun `a message is read when that one or a later one was`() {
        val (third, second, first) = listOf(message(3), message(2, 0), message(1, 1))
        val marks = ReadMarks.of(listOf(third, second, first))
        assertThat(listOf(third, second, first).map(marks::isRead)).containsExactly(false, true, true).inOrder()
        assertThat(marks.withReaders(first).readReceiptState.receipts.map { it.userId }).hasSize(2)
        assertThat(marks.withReaders(second).readReceiptState.receipts.map { it.userId }).hasSize(1)
    }

    @Test
    fun `nothing is read before anybody did`() {
        assertThat(ReadMarks.NONE.isRead(message(1))).isFalse()
        assertThat(ReadMarks.of(listOf(message(1))).isRead(message(1))).isFalse()
    }
}
