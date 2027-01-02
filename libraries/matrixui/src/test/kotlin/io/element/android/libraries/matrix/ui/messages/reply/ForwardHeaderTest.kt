/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.reply

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ForwardHeaderTest {
    @Test
    fun `a quoted forwarded message shows what it says`() {
        assertThat("Forwarded message from seva_hul\n\n> the buses are\n> a bit large".withoutForwardHeader()).isEqualTo("the buses are\na bit large")
    }

    @Test
    fun `without a text, it says who it's from`() {
        assertThat("Forwarded message from seva_hul".withoutForwardHeader()).isEqualTo("Forwarded message from seva_hul")
        assertThat("Forwarded to you\nall".withoutForwardHeader()).isEqualTo("Forwarded to you\nall")
    }
}
