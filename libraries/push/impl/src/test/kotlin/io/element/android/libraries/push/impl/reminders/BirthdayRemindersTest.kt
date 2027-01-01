/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import io.element.android.libraries.matrix.api.telemat.Birthday
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class BirthdayRemindersTest {
    private val settings = AccountSettingsValues(birthdays = mapOf(RoomId("!a:s") to Birthday.parse("1990-05-17")!!))

    private fun times(now: String, settings: AccountSettingsValues = this.settings) =
        birthdayReminders(settings, Instant.parse(now).toEpochMilli(), ZoneOffset.UTC).map { Instant.ofEpochMilli(it.at).toString() }

    @Test
    fun `a birthday is told of in its morning, each year`() {
        assertThat(times("2027-01-01T12:00:00Z")).containsExactly("2027-05-17T09:00:00Z")
        // Also later that day, when the phone was off in the morning.
        assertThat(times("2027-05-17T22:00:00Z")).containsExactly("2027-05-17T09:00:00Z")
        assertThat(times("2027-05-18T00:10:00Z")).containsExactly("2028-05-17T09:00:00Z")
    }

    @Test
    fun `and the day before, if the user wants`() {
        val both = settings.copy(birthdayDayBefore = true)
        assertThat(times("2027-05-16T08:00:00Z", both)).containsExactly("2027-05-17T09:00:00Z", "2027-05-16T09:00:00Z")
        assertThat(times("2027-05-17T08:00:00Z", both)).containsExactly("2027-05-17T09:00:00Z", "2028-05-16T09:00:00Z")
    }

    @Test
    fun `birthdays are kept with the year or without it`() {
        for (text in listOf("1990-05-17", "--12-01", "--02-29")) assertThat(Birthday.parse(text).toString()).isEqualTo(text)
        for (text in listOf("", "--13-01", "--02-30", "17.5.1990")) assertThat(Birthday.parse(text)).isNull()
    }
}
