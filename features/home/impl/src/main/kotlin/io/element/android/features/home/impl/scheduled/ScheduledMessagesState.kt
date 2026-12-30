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
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the "Scheduled messages" row at the top of the room list shows. */
@Immutable
data class ScheduledSummary(
    val count: Int,
    val nextAtMillis: Long,
    val nextRoomName: String?,
)

/** The "Scheduled messages" row, set by the home screen; null when there are none, and in the archive. */
val LocalScheduledRow = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** The messages, soonest first, by the day they are sent. */
internal fun scheduledByDay(
    messages: List<ScheduledMessage>,
    zone: ZoneId = ZoneId.systemDefault(),
): Map<LocalDate, List<ScheduledMessage>> = messages
    .sortedBy { it.sendAtMillis }
    .groupBy { Instant.ofEpochMilli(it.sendAtMillis).atZone(zone).toLocalDate() }
