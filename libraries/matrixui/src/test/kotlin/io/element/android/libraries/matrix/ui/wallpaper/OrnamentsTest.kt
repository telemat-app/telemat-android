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
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import java.time.LocalDateTime

class OrnamentsTest : RobolectricTest() {
    @Test
    fun `it changes every hour within its group, from the one chosen`() {
        val noon = LocalDateTime.parse("2027-09-10T12:00:00")
        val forest = WallpaperSetting(id = "forest", since = noon.hourSince1970())
        assertThat((0L..3L).map { forest.current(noon.plusHours(it), BUILT_IN_ORNAMENTS) }).containsExactly("forest", "sea", "meadow", "forest").inOrder()
        assertThat(forest.copy(hourly = false).current(noon.plusHours(1), BUILT_IN_ORNAMENTS)).isEqualTo("forest")
        assertThat(forest.copy(id = "samhain").current(noon.plusHours(1), BUILT_IN_ORNAMENTS)).isEqualTo("samhain")
        assertThat(forest.copy(id = "none").current(noon.plusHours(1), BUILT_IN_ORNAMENTS)).isEqualTo("none")
        assertThat(WallpaperSetting().current(noon, BUILT_IN_ORNAMENTS)).isNull()
    }

    @Test
    fun `the default one exists, and each has its own id`() {
        val ids = BUILT_IN_ORNAMENTS.flatMap { group -> group.ornaments.map { it.id } }
        assertThat(ids).contains(DEFAULT_ORNAMENT)
        assertThat(ids).containsNoDuplicates()
    }

    @Test
    fun `those on the web take the place of the built-in ones, with the tiles that came with the app`() {
        val cats = BUILT_IN_ORNAMENTS.ornament("cats")!!
        fun item(id: String, version: String) =
            """{"id":"$id","title":"T","about":"A","ground":["#f4f2ee","#17191c"],"version":"$version"}"""
        val groups = parseOrnaments(
            """[{"group":"New","ornaments":[${item("cats", cats.version)},${item("kilim", "00000000")},${item("../evil", "00")}]},{"group":"Empty","ornaments":[]}]"""
        )
        assertThat(groups.map { it.title }).containsExactly("New")
        assertThat(groups.single().ornaments.map { it.id }).containsExactly("cats", "kilim").inOrder()
        assertThat(groups.ornament("cats")?.light).isEqualTo(cats.light)
        assertThat(groups.ornament("cats")?.lightGround).isEqualTo(0xFFF4F2EE)
        // Drawn anew since, so it's downloaded.
        assertThat(groups.ornament("kilim")?.light).isNull()
    }
}
