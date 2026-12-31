/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.scheduled

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.telemat.Reminder
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the row about later at the top of the room list shows: the reminders and the scheduled messages of every chat.
 *
 * @param count how many reminders are due, or when none is, how much is to come.
 * @param dueNames the chats with a message to come back to now.
 * @param nextAtMillis when the next is to come, when none is due.
 */
@Immutable
data class LaterSummary(
    val title: String,
    val count: Int,
    val dueNames: ImmutableList<String> = persistentListOf(),
    val nextAtMillis: Long? = null,
    val nextRoomName: String? = null,
)

/** The summary, or null when nothing has a time: the messages to answer are under Unanswered. */
internal fun laterSummary(
    scheduled: List<ScheduledMessage>,
    reminders: List<Reminder>,
    now: Long,
    nameOf: (RoomId) -> String?,
): LaterSummary? {
    val timed = reminders.filter { it.at != null }
    if (scheduled.isEmpty() && timed.isEmpty()) return null
    val title = when {
        timed.isEmpty() -> "Scheduled messages"
        scheduled.isEmpty() -> "Reminders"
        else -> "Reminders and scheduled"
    }
    val due = timed.filter { it.isDue(now) }
    if (due.isNotEmpty()) {
        return LaterSummary(title, due.size, dueNames = due.map { nameOf(it.roomId) ?: "Chat" }.distinct().toImmutableList())
    }
    val (roomId, at) = (scheduled.map { it.roomId to it.sendAtMillis } + timed.mapNotNull { r -> r.at?.let { r.roomId to it } }).minBy { it.second }
    return LaterSummary(title, scheduled.size + timed.size, nextAtMillis = at, nextRoomName = nameOf(roomId))
}

/** The row about later, set by the home screen; null when there is nothing, and in the archive. */
val LocalScheduledRow = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The messages, soonest first, by the day they are sent. */
internal fun scheduledByDay(
    messages: List<ScheduledMessage>,
    zone: ZoneId = ZoneId.systemDefault(),
): Map<LocalDate, List<ScheduledMessage>> = messages
    .sortedBy { it.sendAtMillis }
    .groupBy { Instant.ofEpochMilli(it.sendAtMillis).atZone(zone).toLocalDate() }
