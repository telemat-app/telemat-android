/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.RoomId
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/** The ornament of who hasn't chosen one, or none. */
const val DEFAULT_ORNAMENT = "persian"

/** How much of an ornament is seen behind the messages. */
enum class WallpaperStrength(val key: String) {
    Soft("soft"),
    Medium("medium"),
    Rich("rich"),
}

/**
 * The background of chats.
 *
 * @property id an ornament, "none", or null until the settings are read.
 * @property holidays whether a holiday's ornament takes its place on the days of the holiday.
 * @property hourly whether it changes every hour to the next one of its group.
 * @property since the hour it was chosen in, counted from 1970: it's the first to be seen.
 */
data class WallpaperSetting(
    val id: String? = null,
    val strength: WallpaperStrength = WallpaperStrength.Medium,
    val holidays: Boolean = false,
    val hourly: Boolean = true,
    val since: Long = 0,
)

/** The ornament behind a chat's messages on a day: the chat's own, its person's birthday's or a holiday's, or [general], the one for all. */
fun AccountSettingsValues.wallpaperOf(roomId: RoomId, day: LocalDate, isBirthday: Boolean = false, general: String? = wallpaper.id): String? {
    val holiday = if (isBirthday) "korovai" else holidayOrnament(day)
    return chatWallpapers[roomId] ?: holiday.takeIf { wallpaper.holidays } ?: general
}

// The first day of each: both follow the moon, so they're listed.
private val LUNAR_NEW_YEAR =
    listOf("2027-02-06", "2028-01-26", "2029-02-13", "2030-02-03", "2031-01-23", "2032-02-11", "2033-01-31", "2034-02-19", "2035-02-08").map(LocalDate::parse)
private val DIWALI =
    listOf("2027-10-29", "2028-10-17", "2029-11-05", "2030-10-26", "2031-11-14", "2032-11-02", "2033-10-22", "2034-11-10", "2035-10-30").map(LocalDate::parse)

/** Western Easter, by the Gregorian calendar. */
internal fun easter(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val n = h + l - 7 * m + 114
    return LocalDate.of(year, n / 31, n % 31 + 1)
}

/** Orthodox Easter, by the Julian calendar, as a date of ours; 13 days apart until 2099. */
internal fun orthodoxEaster(year: Int): LocalDate {
    val d = (19 * (year % 19) + 15) % 30
    val e = (2 * (year % 4) + 4 * (year % 7) - d + 34) % 7
    val n = d + e + 114
    return LocalDate.of(year, n / 31, n % 31 + 1).plusDays(13)
}

/** The ornament of the holiday a day belongs to. */
fun holidayOrnament(day: LocalDate): String? {
    val date = day.monthValue * 100 + day.dayOfMonth
    fun isNear(holiday: LocalDate, before: Long, after: Long) = day in holiday.minusDays(before)..holiday.plusDays(after)
    return when {
        // Christmas, by both calendars, and New Year, by both too.
        date in 1223..1227 || date in 106..107 -> "pavuk"
        date >= 1230 || date <= 102 || date in 113..114 -> "malanka"
        LUNAR_NEW_YEAR.any { isNear(it, 1, 2) } -> "jianzhi"
        date in 319..322 -> "nowruz"
        isNear(easter(day.year), 2, 1) || isNear(orthodoxEaster(day.year), 2, 1) -> "pysanka"
        // Vyshyvanka Day is the third Thursday of May.
        day.month == Month.MAY && day.dayOfWeek == DayOfWeek.THURSDAY && day.dayOfMonth in 15..21 -> "vyshyvanka"
        date in 623..624 || date in 706..707 -> "kupala"
        date in 823..824 -> "nyva"
        DIWALI.any { isNear(it, 1, 1) } -> "kolam"
        date in 1030..1031 -> "samhain"
        date in 1101..1102 -> "papel"
        else -> null
    }
}
