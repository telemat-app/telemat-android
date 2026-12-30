/*
 * Copyright (c) 2026 Seva.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.SemanticColors
import io.element.android.libraries.preferences.api.store.AccentColor

/**
 * @property main buttons, links, badges and selected items.
 * @property pressed [main] while it's pressed or hovered.
 * @property bubble the background of the user's own messages, and of the accented badges.
 * @property subtle a barely tinted background.
 * @property border the outline of an accented item.
 */
private class AccentPalette(
    val main: Color,
    val pressed: Color,
    val bubble: Color,
    val subtle: Color,
    val border: Color,
)

private val blueLight = AccentPalette(Color(0xFF1F78E0), Color(0xFF0558C7), Color(0xFFDCEBFE), Color(0xFFEDF5FF), Color(0xFF7EAFF6))
private val blueDark = AccentPalette(Color(0xFF6BA6F5), Color(0xFFA1C4F8), Color(0xFF1C3654), Color(0xFF17263A), Color(0xFF2F5F9E))
private val greenLight = AccentPalette(Color(0xFF007A61), Color(0xFF005C45), Color(0xFFD9F4E3), Color(0xFFEDFAF3), Color(0xFF4CC9A0))
private val greenDark = AccentPalette(Color(0xFF2BC296), Color(0xFF72D5AE), Color(0xFF173F33), Color(0xFF142B25), Color(0xFF217560))
private val purpleLight = AccentPalette(Color(0xFF7A47F1), Color(0xFF5D26CD), Color(0xFFE9E4FF), Color(0xFFF4F1FF), Color(0xFFB1A0FF))
private val purpleDark = AccentPalette(Color(0xFFAD9CFE), Color(0xFFC4BAFF), Color(0xFF352D58), Color(0xFF26223C), Color(0xFF6550B8))

/** The colours with [accent] instead of the plain black and white ones. Errors, warnings and the greys stay as they are. */
internal fun SemanticColors.withAccent(accent: AccentColor): SemanticColors {
    val palette = when (accent) {
        AccentColor.Blue -> if (isLight) blueLight else blueDark
        AccentColor.Green -> if (isLight) greenLight else greenDark
        AccentColor.Purple -> if (isLight) purpleLight else purpleDark
        AccentColor.Monochrome -> return this
    }
    return copy(
        bgAccentRest = palette.main,
        bgAccentHovered = palette.pressed,
        bgAccentPressed = palette.pressed,
        bgAccentSelected = palette.main.copy(alpha = 0.14f),
        bgAccentSubtle = palette.subtle,
        bgActionPrimaryRest = palette.main,
        bgActionPrimaryHovered = palette.pressed,
        bgActionPrimaryPressed = palette.pressed,
        bgBadgeAccent = palette.bubble,
        borderAccentPrimary = palette.main,
        borderAccentSubtle = palette.border,
        gradientActionStop1 = palette.main,
        gradientActionStop2 = palette.main,
        gradientActionStop3 = palette.main,
        gradientActionStop4 = palette.pressed,
        gradientSubtleStop1 = palette.main.copy(alpha = 0.20f),
        gradientSubtleStop2 = palette.main.copy(alpha = 0.14f),
        gradientSubtleStop3 = palette.main.copy(alpha = 0.09f),
        gradientSubtleStop4 = palette.main.copy(alpha = 0.05f),
        gradientSubtleStop5 = palette.main.copy(alpha = 0.02f),
        iconAccentPrimary = palette.main,
        iconAccentTertiary = palette.main,
        textActionAccent = palette.main,
        textBadgeAccent = if (isLight) palette.pressed else palette.main,
    )
}

/** The colour that stands for [accent] in the settings. */
@Composable
fun accentPreviewColor(accent: AccentColor): Color {
    val isLight = ElementTheme.colors.isLight
    return when (accent) {
        AccentColor.Blue -> if (isLight) blueLight.main else blueDark.main
        AccentColor.Green -> if (isLight) greenLight.main else greenDark.main
        AccentColor.Purple -> if (isLight) purpleLight.main else purpleDark.main
        AccentColor.Monochrome -> ElementTheme.colors.textPrimary
    }
}
