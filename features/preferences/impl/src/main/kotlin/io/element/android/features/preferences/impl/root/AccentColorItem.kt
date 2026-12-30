/*
 * Copyright (c) 2026 Seva.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.accentPreviewColor
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.preferences.api.store.AccentColor

/** The accent colours to pick from, applied as soon as one is tapped. */
@Composable
internal fun AccentColorItem(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier,
        content = { Text(stringResource(R.string.screen_settings_accent_color)) },
        supportingContent = {
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AccentColor.entries.forEach { color ->
                    val name = stringResource(color.nameRes())
                    val preview = accentPreviewColor(color)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .selectable(selected = color == selected, role = Role.RadioButton, onClick = { onSelect(color) })
                            .semantics { contentDescription = name }
                            .then(if (color == selected) Modifier.border(2.dp, preview, CircleShape) else Modifier)
                            .padding(6.dp)
                            .background(preview, CircleShape),
                    )
                }
            }
        },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Edit())),
    )
}

private fun AccentColor.nameRes() = when (this) {
    AccentColor.Blue -> R.string.screen_settings_accent_color_blue
    AccentColor.Green -> R.string.screen_settings_accent_color_green
    AccentColor.Purple -> R.string.screen_settings_accent_color_purple
    AccentColor.Monochrome -> R.string.screen_settings_accent_color_monochrome
}

@PreviewsDayNight
@Composable
internal fun AccentColorItemPreview() = ElementPreview {
    AccentColorItem(selected = AccentColor.Blue, onSelect = {})
}
