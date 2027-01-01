/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import org.junit.Test
import java.time.LocalDate

class WallpaperTest {
    @Test
    fun `both Easters`() {
        assertThat((2024..2028).map { easter(it).toString() }).containsExactly("2024-03-31", "2025-04-20", "2026-04-05", "2027-03-28", "2028-04-16").inOrder()
        assertThat((2024..2028).map { orthodoxEaster(it).toString() })
            .containsExactly("2024-05-05", "2025-04-20", "2026-04-12", "2027-05-02", "2028-04-16").inOrder()
    }

    @Test
    fun `a chat's own comes first, then a holiday's, then the one for all chats`() {
        val settings = AccountSettingsValues(
            wallpaper = WallpaperSetting(id = "kilim", holidays = true),
            chatWallpapers = mapOf(RoomId("!a:s") to "cats"),
        )
        val christmas = LocalDate.parse("2026-12-24")
        assertThat(settings.wallpaperOf(RoomId("!a:s"), christmas)).isEqualTo("cats")
        assertThat(settings.wallpaperOf(RoomId("!b:s"), christmas)).isEqualTo("pavuk")
        assertThat(settings.wallpaperOf(RoomId("!b:s"), LocalDate.parse("2027-09-10"))).isEqualTo("kilim")
    }
}
