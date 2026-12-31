/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import java.time.LocalDateTime
import java.util.Locale

/** The key of the hours of every chat that's in no tab with its own. */
const val ALL_CHATS = "all"

private val DAY_NAMES = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/**
 * When a tab's chats notify, by the device's clock.
 *
 * @param days 1 for Monday to 7 for Sunday.
 * @param from "HH:MM".
 * @param to "HH:MM". An end before the start is on the next day; the same time is the whole day.
 */
data class NotifyHours(
    val days: Set<Int> = setOf(1, 2, 3, 4, 5),
    val from: String = "09:00",
    val to: String = "18:00",
) {
    /** Whether these hours have the time in them. */
    fun isWithin(time: LocalDateTime): Boolean {
        val minutes = time.hour * 60 + time.minute
        val start = toMinutes(from)
        val end = toMinutes(to)
        val today = time.dayOfWeek.value
        val yesterday = if (today == 1) 7 else today - 1
        return when {
            start == end -> today in days
            start < end -> today in days && minutes in start until end
            else -> (today in days && minutes >= start) || (yesterday in days && minutes < end)
        }
    }

    /** In a few words, e.g. "Mon–Fri, 09:00–18:00". */
    fun describe(): String {
        if (days.isEmpty()) return "Never"
        val runs = mutableListOf<MutableList<Int>>()
        for (day in days.sorted()) {
            if (runs.lastOrNull()?.last() == day - 1) runs.last() += day else runs += mutableListOf(day)
        }
        val names = runs.joinToString { run ->
            if (run.size > 2) "${dayName(run.first())}–${dayName(run.last())}" else run.joinToString { dayName(it) }
        }
        val whichDays = if (days.size == 7) "Every day" else names
        return if (from == to) "$whichDays, all day" else "$whichDays, $from–$to"
    }

    companion object {
        /** Of 1 for Monday to 7 for Sunday, e.g. "Mon". */
        fun dayName(day: Int): String = DAY_NAMES[day - 1]

        fun toMinutes(time: String): Int {
            val (hours, minutes) = time.split(":").map { it.toIntOrNull() ?: 0 }.let { it.getOrElse(0) { 0 } to it.getOrElse(1) { 0 } }
            return hours * 60 + minutes
        }

        fun toTime(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    }
}

/**
 * Whether a chat is quiet now: outside the hours of its tabs, or without any there, of all chats.
 *
 * @param spaces the spaces the chat is in, also through others.
 */
fun Map<String, NotifyHours>.isQuiet(spaces: Set<String>, time: LocalDateTime): Boolean {
    val own = filterKeys { it != ALL_CHATS && it in spaces }.values
    if (own.isNotEmpty()) return own.none { it.isWithin(time) }
    return get(ALL_CHATS)?.isWithin(time) == false
}
