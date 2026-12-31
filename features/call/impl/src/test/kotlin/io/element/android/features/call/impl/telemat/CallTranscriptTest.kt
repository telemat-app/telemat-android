/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CallTranscriptTest {
    @Test
    fun `the summary is above who said what`() {
        val content = transcriptMessages(listOf(line("Hi <you>", "Ann"), line("Bye", "Bob")), "They met.\nAnd left.").single()
        val blocks = content.getString("body").split("\n\n")
        assertThat(blocks[0]).startsWith("📝 Call transcript, ")
        assertThat(blocks[1]).isEqualTo("They met.\nAnd left.")
        assertThat(blocks[2].lines().map { it.substringAfter("] ") }).containsExactly("Ann: Hi <you>", "Bob: Bye").inOrder()
        assertThat(content.getString("formatted_body")).contains("Ann: Hi &lt;you&gt;")
        assertThat(content.getJSONObject(CALL_TRANSCRIPT_OF_KEY).getString("summary")).isEqualTo("They met.\nAnd left.")
    }

    @Test
    fun `a long call takes several messages`() {
        val messages = transcriptMessages(List(5) { line("a".repeat(10_000), "Ann") }, "Short")
        assertThat(messages).hasSize(3)
        assertThat(messages[1].getString("body")).contains("(2/3)")
        assertThat(messages.map { it.getJSONObject(CALL_TRANSCRIPT_OF_KEY).has("summary") }).containsExactly(true, false, false).inOrder()
    }

    private fun line(text: String, name: String) = CallLine(start = 1_000_000, end = 1_005_000, text = text, name = name)
}
