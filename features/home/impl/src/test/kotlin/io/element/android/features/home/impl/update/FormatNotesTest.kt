/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.update

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormatNotesTest {
    @Test
    fun `lists, headings and bold are shown as such, without their marks`() {
        val notes = formatNotes("## New\n- **Albums** to WhatsApp\n* 2 * 3 stays\n")
        assertThat(notes.text).isEqualTo("New\n• Albums to WhatsApp\n• 2 * 3 stays")
        assertThat(notes.spanStyles.map { notes.text.substring(it.start, it.end) }).containsExactly("New", "Albums").inOrder()
    }
}
