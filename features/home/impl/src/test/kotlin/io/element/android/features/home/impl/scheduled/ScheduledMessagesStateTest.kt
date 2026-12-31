/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.scheduled

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.telemat.Reminder
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduledMessagesStateTest {
    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")

    private fun message(id: String, day: Int, hour: Int) = ScheduledMessage(
        delayId = id,
        roomId = RoomId("!a:s"),
        body = id,
        sendAtMillis = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli(),
    )

    @Test
    fun `groups messages by the local day, soonest first`() {
        val days = scheduledByDay(listOf(message("c", 31, 1), message("b", 30, 23), message("a", 30, 5)), zone)
        assertThat(days.mapValues { (_, messages) -> messages.map { it.delayId } }.toList()).containsExactly(
            LocalDate.of(2026, 12, 30) to listOf("a", "b"),
            LocalDate.of(2026, 12, 31) to listOf("c"),
        ).inOrder()
    }

    @Test
    fun `the row is about what's due first, then what's next`() {
        fun reminder(id: String, at: Long?) = Reminder(EventId("\$$id"), RoomId("!$id:s"), at, created = 1)
        val names = { roomId: RoomId -> roomId.value }
        assertThat(laterSummary(emptyList(), listOf(reminder("a", null)), 10, names)).isNull()
        val scheduled = message("m", 30, 5)
        val next = laterSummary(listOf(scheduled), listOf(reminder("a", 20)), 10, names)!!
        assertThat(next.title).isEqualTo("Reminders and scheduled")
        assertThat(next.count).isEqualTo(2)
        assertThat(next.nextAtMillis).isEqualTo(20)
        assertThat(next.nextRoomName).isEqualTo("!a:s")
        val due = laterSummary(listOf(scheduled), listOf(reminder("a", 5), reminder("b", 20)), 10, names)!!
        assertThat(due.count).isEqualTo(1)
        assertThat(due.dueNames).containsExactly("!a:s")
    }
}
