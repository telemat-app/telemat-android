/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme

import androidx.compose.ui.graphics.Color
import io.element.android.compound.tokens.generated.SemanticColors

/** Paper by lamplight: warmer grounds, as in the web app. */
internal fun SemanticColors.inEvening(isEvening: Boolean): SemanticColors = when {
    !isEvening -> this
    isLight -> copy(
        bgCanvasDefault = Color(0xFFFFFAF0),
        bgCanvasDefaultLevel1 = Color(0xFFFFFAF0),
        bgCanvasDisabled = Color(0xFFF7EFE0),
        bgSubtlePrimary = Color(0xFFEFE4D1),
        bgSubtleSecondary = Color(0xFFF7EFE0),
        bgSubtleSecondaryLevel0 = Color(0xFFF7EFE0),
    )
    else -> copy(
        bgCanvasDefault = Color(0xFF17130E),
        bgCanvasDefaultLevel1 = Color(0xFF1F1A13),
        bgCanvasDisabled = Color(0xFF1F1A13),
        bgSubtlePrimary = Color(0xFF322A1F),
        bgSubtleSecondary = Color(0xFF2A231A),
        bgSubtleSecondaryLevel0 = Color(0xFF17130E),
    )
}
