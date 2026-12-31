/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer

import androidx.compose.runtime.staticCompositionLocalOf

/** What an empty message box says, when it's something else than usual, e.g. where the message goes. */
val LocalComposerHint = staticCompositionLocalOf<String?> { null }
