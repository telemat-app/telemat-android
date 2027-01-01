/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.telemat.DEFAULT_ORNAMENT
import io.element.android.libraries.matrix.api.telemat.WallpaperSetting
import org.junit.Test
import java.time.LocalDateTime

class OrnamentsTest {
    @Test
    fun `it changes every hour within its group, from the one chosen`() {
        val noon = LocalDateTime.parse("2027-09-10T12:00:00")
        val forest = WallpaperSetting(id = "forest", since = noon.hourSince1970())
        assertThat((0L..3L).map { forest.current(noon.plusHours(it)) }).containsExactly("forest", "sea", "meadow", "forest").inOrder()
        assertThat(forest.copy(hourly = false).current(noon.plusHours(1))).isEqualTo("forest")
        assertThat(forest.copy(id = "samhain").current(noon.plusHours(1))).isEqualTo("samhain")
        assertThat(forest.copy(id = "none").current(noon.plusHours(1))).isEqualTo("none")
        assertThat(WallpaperSetting().current(noon)).isNull()
    }

    @Test
    fun `the default one exists, and each has its own id`() {
        val ids = ORNAMENTS.flatMap { group -> group.ornaments.map { it.id } }
        assertThat(ids).contains(DEFAULT_ORNAMENT)
        assertThat(ids).containsNoDuplicates()
    }
}
