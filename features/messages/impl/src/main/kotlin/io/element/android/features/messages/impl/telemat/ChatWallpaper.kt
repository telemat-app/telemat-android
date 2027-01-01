/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.WallpaperStrength
import io.element.android.libraries.matrix.api.telemat.wallpaperOf
import io.element.android.libraries.matrix.ui.wallpaper.Ornament
import io.element.android.libraries.matrix.ui.wallpaper.WallpaperSheet
import io.element.android.libraries.matrix.ui.wallpaper.current
import io.element.android.libraries.matrix.ui.wallpaper.ornament
import io.element.android.libraries.matrix.ui.wallpaper.rememberHour
import io.element.android.libraries.matrix.ui.wallpaper.rememberOrnaments
import kotlinx.coroutines.flow.MutableStateFlow

/** The ornament behind the chat's messages. */
@SingleIn(RoomScope::class)
@Inject
class ChatWallpaper(
    client: MatrixClient,
    private val room: JoinedRoom,
    private val birthday: ChatBirthday,
) {
    val settings = client.telemat.settings
    val isPicking = MutableStateFlow(false)

    @Composable
    fun current(): Ornament? {
        val values by settings.flow.collectAsState()
        val hour = rememberHour()
        val groups = rememberOrnaments()
        return groups.ornament(
            values.wallpaperOf(room.roomId, hour.toLocalDate(), isBirthday = birthday.isToday(), general = values.wallpaper.current(hour, groups))
        )
    }

    @Composable
    fun strength(): WallpaperStrength = settings.flow.collectAsState().value.wallpaper.strength

    @Composable
    fun Picker() {
        val isShown by isPicking.collectAsState()
        if (isShown) WallpaperSheet(settings = settings, chats = listOf(room.roomId), onDismiss = { isPicking.value = false })
    }
}
