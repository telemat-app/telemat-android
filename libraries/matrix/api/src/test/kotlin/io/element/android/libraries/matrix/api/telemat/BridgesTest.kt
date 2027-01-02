/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import org.junit.Test

class BridgesTest {
    @Test
    fun `the IDs bridges make are shown as their messenger`() {
        assertThat(UserId("@telegram_123456:example.org").shown).isEqualTo("Telegram")
        assertThat(UserId("@whatsapp_4915112345678:example.org").shown).isEqualTo("WhatsApp +4915112345678")
        assertThat(UserId("@whatsapp_lid-99:example.org").shown).isEqualTo("WhatsApp")
        assertThat(UserId("@messenger_1:example.org").shown).isEqualTo("FB Messenger")
    }

    @Test
    fun `people on Matrix keep theirs`() {
        assertThat(UserId("@anna:example.org").shown).isEqualTo("@anna:example.org")
        assertThat(UserId("@telegrambot:example.org").shown).isEqualTo("@telegrambot:example.org")
    }

    @Test
    fun `a chat says which account it's from when there are several`() {
        assertThat(chatPlace("WhatsApp", null)).isEqualTo("WhatsApp")
        assertThat(chatPlace("Instagram", OwnAccount(number = 2, photo = null, handle = "@anna"))).isEqualTo("Instagram as @anna")
        assertThat(chatPlace("Instagram", OwnAccount(number = 2, photo = null))).isEqualTo("Instagram as Account 2")
    }
}
