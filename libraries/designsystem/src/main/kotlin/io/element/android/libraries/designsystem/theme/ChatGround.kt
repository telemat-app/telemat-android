/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme

import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** The colour under a chat's ornament, for what has to keep the ornament away; null without an ornament. */
val LocalChatGround = staticCompositionLocalOf<Color?> { null }

/** What draws a piece of the app's ornament behind the bars at the top of its pages; null without one. */
val LocalBarOrnament = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/** The colours of a chat's bar. */
@Composable
fun chatTopAppBarColors(): TopAppBarColors {
    val ground = LocalChatGround.current ?: return TopAppBarDefaults.topAppBarColors()
    return TopAppBarDefaults.topAppBarColors(containerColor = ground, scrolledContainerColor = ground)
}
