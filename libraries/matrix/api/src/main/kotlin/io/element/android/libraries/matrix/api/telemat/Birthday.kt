/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.RoomId
import java.time.DateTimeException
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.ChronoUnit

/**
 * When someone was born, kept as "1990-05-17", or "--05-17" without the year, as in vCards.
 */
data class Birthday(val monthDay: MonthDay, val year: Int? = null) {
    override fun toString() = (year?.toString()?.padStart(4, '0') ?: "-") + monthDay.toString().drop(1)

    /** Today's, or the next one; those born on 29 February celebrate on the 28th in most years. */
    fun next(today: LocalDate): LocalDate = monthDay.atYear(today.year).takeIf { it >= today } ?: monthDay.atYear(today.year + 1)

    fun isOn(day: LocalDate): Boolean = next(day) == day

    /** The age someone turns on the next one. */
    fun age(today: LocalDate): Int? = year?.let { next(today).year - it }?.takeIf { it > 0 }

    fun daysLeft(today: LocalDate): Long = ChronoUnit.DAYS.between(today, next(today))

    companion object {
        private val FORMAT = Regex("^(?:-|(\\d{4}))-(\\d{2})-(\\d{2})$")

        fun parse(text: String): Birthday? {
            val (year, month, day) = FORMAT.find(text)?.destructured ?: return null
            return try {
                Birthday(MonthDay.of(month.toInt(), day.toInt()), year.toIntOrNull())
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}

/** The birthday of a person with these chats, whichever it was written down in. */
fun AccountSettingsValues.birthdayOf(chats: List<RoomId>): Birthday? = chats.firstNotNullOfOrNull { birthdays[it] }
