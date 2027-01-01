/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.calm

import androidx.compose.runtime.staticCompositionLocalOf
import io.element.android.libraries.matrix.api.telemat.CalmState

/** How calm the app is now, for what shows numbers and messages. */
val LocalCalm = staticCompositionLocalOf { CalmState() }
