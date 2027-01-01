/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import io.element.android.libraries.matrix.api.telemat.CalmSetting
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class DigestRemindersTest {
    private fun at(time: String) = LocalDateTime.parse("2027-01-04T$time:00").toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `groups notify at the last time and the next`() {
        val settings = AccountSettingsValues(calm = CalmSetting(digest = listOf("09:00", "15:00")))
        assertThat(digestReminders(settings, at("12:00"), ZoneOffset.UTC).map { it.at }).containsExactly(at("09:00"), at("15:00"))
        assertThat(digestReminders(AccountSettingsValues(), at("12:00"), ZoneOffset.UTC)).isEmpty()
    }

    @Test
    fun `the title counts messages and groups`() {
        val one = HeldMessages(A_ROOM_ID, "Hiking club", 1)
        assertThat(digestTitle(listOf(one))).isEqualTo("1 message in a group")
        assertThat(digestTitle(listOf(one, HeldMessages(A_ROOM_ID_2, "Family", 4)))).isEqualTo("5 messages in 2 groups")
    }
}
