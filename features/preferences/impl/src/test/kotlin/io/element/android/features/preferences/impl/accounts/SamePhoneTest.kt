/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SamePhoneTest {
    @Test
    fun `the code is found on its own and in Telegram's message`() {
        assertThat(SamePhone.telegramCodeIn("12345")).isEqualTo("12345")
        assertThat(SamePhone.telegramCodeIn("Login code: 54321. Do not give this code to anyone.")).isEqualTo("54321")
    }

    @Test
    fun `other numbers aren't taken for it`() {
        assertThat(SamePhone.telegramCodeIn("+4915112345678")).isNull()
        assertThat(SamePhone.telegramCodeIn("12345 or 67890")).isNull()
        assertThat(SamePhone.telegramCodeIn("See you at 8")).isNull()
    }
}
