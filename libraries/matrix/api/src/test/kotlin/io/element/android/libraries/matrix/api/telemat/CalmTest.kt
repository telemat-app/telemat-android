/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class CalmTest {
    private fun at(time: String, day: Int = 10) = LocalDateTime.parse("2027-09-%02dT$time:00".format(day))
    private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `it's off until it's wanted`() {
        assertThat(CalmSetting().at(at("23:00"))).isEqualTo(CalmState())
    }

    @Test
    fun `the evening goes over midnight, with dots`() {
        val calm = CalmSetting(evening = EveningHours())
        for (time in listOf("21:00", "23:59", "00:00", "06:59")) {
            assertThat(calm.at(at(time))).isEqualTo(CalmState(isEvening = true, dots = true))
        }
        for (time in listOf("07:00", "20:59")) assertThat(calm.at(at(time))).isEqualTo(CalmState())
    }

    @Test
    fun `the focus lasts until its time, or until it's ended`() {
        val calm = CalmSetting(focus = Focus(isOn = true, until = at("18:00").millis()))
        assertThat(calm.at(at("17:59")).isFocused).isTrue()
        assertThat(calm.at(at("18:00")).isFocused).isFalse()
        assertThat(CalmSetting(focus = Focus(isOn = true)).at(at("18:00")).isFocused).isTrue()
        assertThat(describeUntil(at("18:00").millis(), LocalDate.parse("2027-09-10"))).isEqualTo("until 18:00")
        assertThat(describeUntil(at("08:00", 11).millis(), LocalDate.parse("2027-09-10"))).isEqualTo("until 08:00 tomorrow")
        assertThat(focusOptions(at("10:00")).map { it.first }).contains("Until 18:00")
        assertThat(focusOptions(at("20:00")).map { it.first }).doesNotContain("Until 18:00")
        assertThat(focusOptions(at("01:00")).toMap()["Until tomorrow"]).isEqualTo(at("08:00").millis())
    }

    @Test
    fun `groups notify at the times of the day`() {
        val times = listOf("09:00", "15:00", "21:00")
        assertThat(digestTimes(times, at("15:00"))).isEqualTo(at("15:00") to at("21:00"))
        assertThat(digestTimes(times, at("03:00"))).isEqualTo(at("21:00", 9) to at("09:00"))
        assertThat(digestTimes(times, at("22:00"))).isEqualTo(at("21:00") to at("09:00", 11))
        assertThat(digestTimes(emptyList(), at("03:00"))).isNull()
    }
}
