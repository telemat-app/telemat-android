/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * What makes the app calmer, each part off until it's wanted.
 *
 * @property dots whether unread chats have a dot rather than how many messages there are.
 * @property hidePreviews whether the chat list has the names only, not what was written.
 * @property evening the hours with warmer colours and dots.
 * @property digest when groups and channels notify, together, "HH:MM" in order; without any, at once.
 * @property focus whether only the favourite chats are listed and notify.
 */
data class CalmSetting(
    val dots: Boolean = false,
    val hidePreviews: Boolean = false,
    val evening: EveningHours? = null,
    val digest: List<String> = emptyList(),
    val focus: Focus = Focus(),
)

data class EveningHours(val from: String = "21:00", val to: String = "07:00")

/** @property until the time in ms it ends by itself, if it does. */
data class Focus(val isOn: Boolean = false, val until: Long? = null)

/**
 * How calm the app is now.
 *
 * @property dots whether dots stand for the numbers.
 */
data class CalmState(
    val isEvening: Boolean = false,
    val isFocused: Boolean = false,
    val focusUntil: Long? = null,
    val dots: Boolean = false,
    val hidePreviews: Boolean = false,
)

private val EVERY_DAY = (1..7).toSet()

fun CalmSetting.at(now: LocalDateTime): CalmState {
    val isEvening = evening?.let { NotifyHours(EVERY_DAY, it.from, it.to).isWithin(now) } == true
    val isFocused = focus.isOn && (focus.until == null || focus.until > now.toMillis())
    return CalmState(
        isEvening = isEvening,
        isFocused = isFocused,
        focusUntil = focus.until.takeIf { isFocused },
        dots = dots || isEvening,
        hidePreviews = hidePreviews,
    )
}

/** Whether what's true now can stop being so by itself. */
internal val CalmSetting.changesWithTime: Boolean get() = evening != null || (focus.isOn && focus.until != null)

/** The last of the times of the day to have come, today or yesterday, and the next one. */
fun digestTimes(times: List<String>, now: LocalDateTime): Pair<LocalDateTime, LocalDateTime>? {
    val all = (-1L..1L).flatMap { days ->
        times.map { now.toLocalDate().plusDays(days).atTime(LocalTime.ofSecondOfDay(NotifyHours.toMinutes(it) * 60L)) }
    }.sorted()
    return (all.lastOrNull { it <= now } ?: return null) to all.first { it > now }
}

/** For how long to focus, to choose from: what's left of the day comes first while there's enough of it. */
fun focusOptions(now: LocalDateTime): List<Pair<String, Long?>> = listOfNotNull(
    "1 hour" to now.plusHours(1).toMillis(),
    if (now.hour in 6..16) "Until 18:00" to now.toLocalDate().atTime(18, 0).toMillis() else null,
    // Before dawn, tomorrow is the morning to come.
    "Until tomorrow" to now.toLocalDate().plusDays(if (now.hour < 4) 0 else 1).atTime(8, 0).toMillis(),
    "Until I end it" to null,
)

/** "until 18:00", or with the day if it's another one. */
fun describeUntil(until: Long?, today: LocalDate = LocalDate.now()): String {
    val time = java.time.Instant.ofEpochMilli(until ?: return "until you end it").atZone(ZoneId.systemDefault()).toLocalDateTime()
    val clock = time.format(DateTimeFormatter.ofPattern("HH:mm"))
    return if (time.toLocalDate() == today) "until $clock" else "until $clock tomorrow"
}

private fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
