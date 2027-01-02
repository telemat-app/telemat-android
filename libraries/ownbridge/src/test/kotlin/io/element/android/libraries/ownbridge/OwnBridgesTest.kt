/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.ownbridge

import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.json.JSONObject
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class OwnBridgesTest : RobolectricTest() {
    private val registration = JSONObject(
        """{"id": "own0123456789_telegram", "as_token": "aaa", "hs_token": "hhh", "puppet_token": "ppp", "prefix": "own0123456789_telegram_",
        "bot": "own0123456789_telegrambot", "user_id": "@vera:example.org", "server_name": "example.org", "network_config": {"api_id": 1}}"""
    )

    @Test
    fun `the configuration has no placeholder left, and requires encryption`() {
        val template = RuntimeEnvironment.getApplication().assets.open("own_bridge.yaml").bufferedReader().readText()
        val config = ownBridgeConfig(template, "Telegram", "https://example.org/", registration, File("/data/x"), "abc123")
        assertThat(config).doesNotContain("\${")
        assertThat(config).contains("address: https://example.org\n")
        assertThat(config).contains("username_template: own0123456789_telegram_{{.}}")
        assertThat(config).contains("require: true")
        assertThat(config).contains("pickle_key: abc123")
        assertThat(config).contains("""network: {"api_id":1}""")
        assertThat(config).contains("file:/data/x/bridge.db")
    }

    @Test
    fun `a bridge is there until it's removed`() {
        val sut = OwnBridges(RuntimeEnvironment.getApplication())
        sut.add("telegram", "Telegram", "https://example.org", registration)
        val bridge = sut.all().single()
        assertThat(bridge.network).isEqualTo("telegram")
        assertThat(sut.find("@vera:example.org", "telegram")?.dir).isEqualTo(bridge.dir)
        assertThat(sut.find("@other:example.org", "telegram")).isNull()
        val pickleKey = Regex("pickle_key: (\\w+)").find(bridge.config.readText())!!.groupValues[1]
        assertThat(pickleKey).hasLength(64)
        sut.pause(bridge)
        assertThat(sut.all().single().isPaused).isTrue()
        sut.add("telegram", "Telegram", "https://example.org", registration)
        assertThat(sut.all().single().isPaused).isFalse()
        // Else it can't read its own keys any more.
        assertThat(bridge.config.readText()).contains("pickle_key: $pickleKey")
        sut.remove(bridge)
        assertThat(sut.all()).isEmpty()
        assertThat(bridge.dir.exists()).isFalse()
    }

    @Test
    fun `the key a bridge of the first version made stays`() {
        val sut = OwnBridges(RuntimeEnvironment.getApplication())
        sut.add("telegram", "Telegram", "https://example.org", registration)
        val bridge = sut.all().single()
        bridge.dir.resolve("pickle.key").delete()
        val made = "aB3".repeat(20)
        bridge.config.writeText("encryption:\n    # Pickle key\n    pickle_key: $made\n")
        sut.add("telegram", "Telegram", "https://example.org", registration)
        assertThat(bridge.config.readText()).contains("pickle_key: $made\n")
        sut.remove(bridge)
    }

    @Test
    fun `a bridge that moved away comes back with what it had since`() {
        val sut = OwnBridges(RuntimeEnvironment.getApplication())
        sut.add("telegram", "Telegram", "https://example.org", registration, database = "old".toByteArray())
        sut.all().single().movedAway.createNewFile()
        assertThat(sut.find("@vera:example.org", "telegram")).isNull()
        sut.add("telegram", "Telegram", "https://example.org", registration, database = "new".toByteArray())
        assertThat(sut.find("@vera:example.org", "telegram")?.database?.readText()).isEqualTo("new")
        sut.remove(sut.all().single())
    }

    @Test
    fun `a backup opens with its key only`() {
        val sut = OwnBridges(RuntimeEnvironment.getApplication())
        val key = ByteArray(32) { it.toByte() }
        val sealed = OwnBridgeBackup.seal("which chat is which".toByteArray(), key)
        assertThat(String(sealed, Charsets.ISO_8859_1)).doesNotContain("chat")
        assertThat(sut.openBackup(sealed, key)?.decodeToString()).isEqualTo("which chat is which")
        assertThat(sut.openBackup(sealed, ByteArray(32))).isNull()
    }

    @Test
    fun `a bridge that keeps ending is started ever more seldom`() {
        assertThat(nextWait(2.seconds, ranFor = 1.seconds)).isEqualTo(4.seconds)
        assertThat(nextWait(8.minutes, ranFor = 1.seconds)).isEqualTo(10.minutes)
        assertThat(nextWait(8.minutes, ranFor = 60.minutes)).isEqualTo(2.seconds)
    }
}
