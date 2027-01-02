/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PersonMatchTest {
    @Test
    fun `the same name is found in any order, spelling or alphabet`() {
        assertThat(likeness("Anna Berg", "berg, ANNA")).isEqualTo(3)
        assertThat(likeness("Софія", "Sofiya")).isEqualTo(3)
        assertThat(likeness("Юлия Гордеева", "Yuliia Gordeeva")).isEqualTo(3)
        assertThat(likeness("Anča Ovsíková", "Anca Ovsikova")).isEqualTo(3)
        assertThat(likeness("Євген", "Yevhen")).isEqualTo(3)
    }

    @Test
    fun `less alike without the surname, and less yet when only one name is shared`() {
        assertThat(likeness("Sofia", "Sofia Rossi")).isEqualTo(2)
        assertThat(likeness("Anna Berg", "Anna Long")).isEqualTo(1)
    }

    @Test
    fun `others, phone numbers and initials aren't alike`() {
        assertThat(likeness("Anna", "Hanna")).isEqualTo(0)
        assertThat(likeness("+43 123 456", "+43 123 789")).isEqualTo(0)
        assertThat(likeness("J. Smith", "J. Miller")).isEqualTo(0)
        assertThat(likeness("", "Anna")).isEqualTo(0)
    }

    @Test
    fun `a part of a name is found in any alphabet`() {
        assertThat(isNameFound("Софія К.", "sof")).isTrue()
        assertThat(isNameFound("Anna Berg", "a be")).isTrue()
        assertThat(isNameFound("+43 123 456", "+43 1")).isTrue()
        assertThat(isNameFound("Anna", "🙂")).isFalse()
    }
}
