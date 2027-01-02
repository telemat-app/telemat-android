/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ConnectWaysTest {
    private fun flows(vararg ids: String) = ids.map { BridgeLoginFlow(it, "Name of $it", "") }

    @Test
    fun `bots' and manual sign-ins are never offered, and the code to scan is for another phone`() {
        val ways = connectWays("telegram", flows("qr", "phone", "bot", "manual"))
        assertThat(ways.main.map { it.id }).containsExactly("phone")
        assertThat(ways.other.map { it.id }).containsExactly("qr")
    }

    @Test
    fun `signing in on the website comes first, passwords are other ways`() {
        val ways = connectWays("instagram", flows("android", "instagram", "instagram-password"))
        assertThat(ways.main.map { it.id }).containsExactly("instagram")
        assertThat(ways.other.map { it.id }).containsExactly("android", "instagram-password").inOrder()
    }

    @Test
    fun `only what the bridge has is offered`() {
        val ways = connectWays("messenger", flows("messenger"))
        assertThat(ways.main.map { it.id }).containsExactly("messenger")
        assertThat(ways.other).isEmpty()
    }

    @Test
    fun `a bridge's new way is in the bridge's words`() {
        assertThat(connectWays("signal", flows("qr", "passkey")).other).containsExactly(ConnectWay("passkey", "Name of passkey", ""))
    }

    @Test
    fun `the facts name who runs the server`() {
        val readers = connectFacts("telegram", "Telegram", "Vera")[1]
        assertThat(readers.title).isEqualTo("Vera could read them")
        assertThat(readers.detail).isEqualTo(
            "The copies here aren't end-to-end encrypted: Vera, who runs this server, has the technical means to. Other people on it can't."
        )
    }

    @Test
    fun `the facts say it too when the server doesn't name anyone, and that WhatsApp's encryption ends here`() {
        val readers = connectFacts("whatsapp", "WhatsApp", null)[1]
        assertThat(readers.title).isEqualTo("Whoever runs this server could read them")
        assertThat(readers.detail).contains("WhatsApp encrypts them end to end, but the copies here aren't")
    }
}
