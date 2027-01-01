/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

private const val PREFIX = "\$birthday"
private const val PREFIX_BEFORE = "\$birthday-tomorrow"

/** When the user is told, by the clock. */
private val MORNING = LocalTime.of(9, 0)

/** Birthdays as reminders, without a message: today's or the next of each person's, and the day before it if the user wants. */
internal fun birthdayReminders(settings: AccountSettingsValues, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<TimedReminder> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return settings.birthdays.flatMap { (roomId, birthday) ->
        fun reminder(prefix: String, daysBefore: Long): TimedReminder {
            val date = birthday.next(today.plusDays(daysBefore)).minusDays(daysBefore)
            return TimedReminder(date.atTime(MORNING).atZone(zone).toInstant().toEpochMilli(), EventId("$prefix:${roomId.value}"), roomId)
        }
        listOfNotNull(reminder(PREFIX, 0), if (settings.birthdayDayBefore) reminder(PREFIX_BEFORE, 1) else null)
    }
}

internal val TimedReminder.isBirthday: Boolean get() = eventId.value.startsWith(PREFIX)
internal val TimedReminder.isBirthdayTomorrow: Boolean get() = eventId.value.startsWith(PREFIX_BEFORE)
