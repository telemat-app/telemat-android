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
import androidx.compose.ui.graphics.Color

/** The colour a chat with an ornament stands on, from its bar to its message box; null without an ornament. */
val LocalChatGround = staticCompositionLocalOf<Color?> { null }

/** The colours of a chat's bar. */
@Composable
fun chatTopAppBarColors(): TopAppBarColors {
    val ground = LocalChatGround.current ?: return TopAppBarDefaults.topAppBarColors()
    return TopAppBarDefaults.topAppBarColors(containerColor = ground, scrolledContainerColor = ground)
}
