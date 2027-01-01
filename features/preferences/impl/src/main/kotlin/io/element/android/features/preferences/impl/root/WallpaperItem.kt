/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.ui.wallpaper.WallpaperSheet
import io.element.android.libraries.matrix.ui.wallpaper.ornament
import io.element.android.libraries.matrix.ui.wallpaper.rememberOrnaments

/** The ornament behind the messages of all chats. */
@Composable
internal fun WallpaperItem(settings: AccountSettings) {
    val values by settings.flow.collectAsState()
    var isPicking by remember { mutableStateOf(false) }
    ListItem(
        content = { Text(stringResource(R.string.screen_settings_wallpaper)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Image())),
        trailingContent = ListItemContent.Text(rememberOrnaments().ornament(values.wallpaper.id)?.title ?: stringResource(R.string.screen_settings_wallpaper_none)),
        onClick = { isPicking = true },
    )
    if (isPicking) WallpaperSheet(settings = settings, roomId = null, onDismiss = { isPicking = false })
}
