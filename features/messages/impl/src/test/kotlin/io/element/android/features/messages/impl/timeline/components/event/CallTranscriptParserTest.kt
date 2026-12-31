/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CallTranscriptParserTest {
    @Test
    fun `takes a transcript apart`() {
        val transcript = callTranscript("📝 Call transcript, 12/31/26 21:00–21:05\n\nThey met.\n\nAnd left.\n\n[21:00] Ann: Hi: you\n[21:01] Bob: Bye")!!
        assertThat(transcript.title).isEqualTo("Call transcript, 12/31/26 21:00–21:05")
        assertThat(transcript.summary).isEqualTo("They met.\n\nAnd left.")
        assertThat(transcript.lines).containsExactly("Ann" to "Hi: you", "Bob" to "Bye").inOrder()
    }

    @Test
    fun `one without a summary has none`() {
        assertThat(callTranscript("📝 Call transcript, today\n\n[21:00] Ann: Hi")!!.summary).isNull()
    }

    @Test
    fun `other messages aren't transcripts`() {
        assertThat(callTranscript("[21:00] Ann: Hi")).isNull()
        assertThat(callTranscript("📝 Call transcript, today")).isNull()
        assertThat(callTranscript("📝 Summary of the call\n\nThey met.")).isNull()
    }
}
