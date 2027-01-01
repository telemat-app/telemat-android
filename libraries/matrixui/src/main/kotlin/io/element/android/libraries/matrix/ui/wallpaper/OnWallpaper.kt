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
import io.element.android.libraries.designsystem.theme.LocalChatGround

/** Keeps an ornament away from what's written right on it. */
@Composable
fun Modifier.readableOnWallpaper(): Modifier = LocalChatGround.current
    ?.let { background(it, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 4.dp) }
    ?: this
