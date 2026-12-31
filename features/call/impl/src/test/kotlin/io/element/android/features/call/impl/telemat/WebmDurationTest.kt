/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

// Chrome's: an Info of 25 bytes.
private const val INFO = "2a d7 b1 83 0f 42 40 4d 80 86 43 68 72 6f 6d 65 57 41 86 43 68 72 6f 6d 65"
private const val DURATION = "44 89 88 40 97 70 00 00 00 00 00"

class WebmDurationTest {
    @Test
    fun `puts the length at the end of Info`() {
        val head = "18 53 80 67 01 ff ff ff ff ff ff ff 15 49 a9 66 99 $INFO 16 54 ae 6b".bytes()
        assertThat(patchWebmHead(head, 1500))
            .isEqualTo("18 53 80 67 01 ff ff ff ff ff ff ff 15 49 a9 66 a4 $INFO $DURATION 16 54 ae 6b".bytes())
    }

    @Test
    fun `keeps how long a longer size is`() {
        assertThat(patchWebmHead("15 49 a9 66 01 00 00 00 00 00 00 19 $INFO".bytes(), 1500))
            .isEqualTo("15 49 a9 66 01 00 00 00 00 00 00 24 $INFO $DURATION".bytes())
        assertThat(patchWebmHead("15 49 a9 66 40 19 $INFO".bytes(), 1500)).isEqualTo("15 49 a9 66 40 24 $INFO $DURATION".bytes())
    }

    @Test
    fun `leaves other files alone`() {
        assertThat(patchWebmHead("00 01 02 03".bytes(), 1500)).isNull()
        assertThat(patchWebmHead("15 49 a9 66 8b $DURATION".bytes(), 1500)).isNull()
    }

    private fun String.bytes() = split(" ").map { it.toInt(16).toByte() }.toByteArray()
}
