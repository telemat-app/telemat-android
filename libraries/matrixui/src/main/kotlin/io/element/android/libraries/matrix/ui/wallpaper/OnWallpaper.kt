/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme

/** Gives what's written right on the ground one of its own, to be read over an ornament. */
@Composable
fun Modifier.readableOnWallpaper(): Modifier = if (LocalIsOnWallpaper.current) {
    background(ElementTheme.colors.bgCanvasDefault, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 4.dp)
} else {
    this
}
