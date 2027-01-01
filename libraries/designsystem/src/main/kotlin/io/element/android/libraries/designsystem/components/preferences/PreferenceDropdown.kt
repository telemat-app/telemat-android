/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.preferences

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.components.preferenceIcon
import io.element.android.libraries.designsystem.preview.ElementThemedPreview
import io.element.android.libraries.designsystem.preview.PreviewGroup
import io.element.android.libraries.designsystem.theme.components.DropdownMenu
import io.element.android.libraries.designsystem.theme.components.DropdownMenuItem
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.toIconSecondaryEnabledColor
import io.element.android.libraries.designsystem.toSecondaryEnabledColor
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

@Composable
fun <T : DropdownOption> PreferenceDropdown(
    title: String,
    selectedOption: T?,
    options: ImmutableList<T>,
    onSelectOption: (T) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    dropDownIcon: ImageVector = CompoundIcons.ChevronDown(),
    @DrawableRes iconResourceId: Int? = null,
    showIconAreaIfNoIcon: Boolean = false,
    /** Shows what's selected under the title, where it has the whole width, rather than beside it. */
    isSelectedOptionBelow: Boolean = false,
) {
    val supportingLines = listOfNotNull(selectedOption?.getText().takeIf { isSelectedOptionBelow }, supportingText)
    var isDropdownExpanded by remember { mutableStateOf(false) }
    ListItem(
        modifier = modifier,
        leadingContent = preferenceIcon(
            icon = icon,
            iconResourceId = iconResourceId,
            showIconAreaIfNoIcon = showIconAreaIfNoIcon,
        ),
        content = {
            Text(
                style = ElementTheme.typography.fontBodyLgRegular,
                modifier = Modifier.fillMaxWidth(),
                text = title,
            )
        },
        supportingContent = supportingLines.takeIf { it.isNotEmpty() }?.let { lines ->
            {
                Column {
                    lines.forEachIndexed { index, line ->
                        Text(
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = if (isSelectedOptionBelow && index == 0) ElementTheme.colors.textActionAccent else Color.Unspecified,
                            text = line,
                        )
                    }
                }
            }
        },
        trailingContent = ListItemContent.Custom(
            content = { isContentEnabled ->
                DropdownTrailingContent(
                    dropDownIcon = dropDownIcon,
                    selectedOption = selectedOption,
                    options = options,
                    onSelectOption = onSelectOption,
                    expanded = isDropdownExpanded,
                    onExpandedChange = { isDropdownExpanded = it },
                    enabled = isContentEnabled,
                    isTextShown = !isSelectedOptionBelow,
                    modifier = Modifier.widthIn(max = 160.dp),
                )
            }
        ),
        enabled = enabled,
        onClick = { isDropdownExpanded = true }.takeIf { !isDropdownExpanded },
    )
}

/**
 * A dropdown option that can be used in a [PreferenceDropdown].
 */
interface DropdownOption {
    /**
     * Returns the text to be displayed for this option.
     */
    @Composable
    fun getText(): String
}

@Composable
private fun <T : DropdownOption> DropdownTrailingContent(
    selectedOption: T?,
    options: ImmutableList<T>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectOption: (T) -> Unit,
    enabled: Boolean,
    isTextShown: Boolean,
    modifier: Modifier = Modifier,
    dropDownIcon: ImageVector = CompoundIcons.ChevronDown(),
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        Text(
            text = selectedOption?.getText().orEmpty().takeIf { isTextShown }.orEmpty(),
            maxLines = 1,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = enabled.toSecondaryEnabledColor(),
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(
            imageVector = dropDownIcon,
            contentDescription = null,
            tint = enabled.toIconSecondaryEnabledColor(),
        )
        DropdownMenu(
            expanded = expanded,
            minWidth = 0.dp,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    enabled = enabled,
                    text = {
                        Text(
                            text = option.getText(),
                            style = ElementTheme.typography.fontBodyMdRegular
                        )
                    },
                    trailingIcon = {
                        if (option == selectedOption) {
                            Icon(
                                imageVector = CompoundIcons.Check(),
                                contentDescription = null,
                                tint = ElementTheme.colors.iconAccentPrimary,
                            )
                        }
                    },
                    onClick = {
                        onSelectOption(option)
                        onExpandedChange(false)
                    },
                )
            }
        }
    }
}

@Preview(group = PreviewGroup.Preferences)
@Composable
internal fun PreferenceDropdownPreview() = ElementThemedPreview {
    val options = listOf(
        object : DropdownOption {
            @Composable
            override fun getText(): String = "Option 1"
        },
        object : DropdownOption {
            @Composable
            override fun getText(): String = "Option 2"
        },
        object : DropdownOption {
            @Composable
            override fun getText(): String = "Option 3"
        },
    ).toImmutableList()

    Column {
        PreferenceDropdown(
            title = "Dropdown",
            supportingText = "Options for dropdown",
            icon = CompoundIcons.Threads(),
            selectedOption = null,
            options = options,
            onSelectOption = {},
        )
        PreferenceDropdown(
            title = "Dropdown",
            supportingText = "Options for dropdown",
            icon = CompoundIcons.Threads(),
            selectedOption = options.first(),
            options = options,
            onSelectOption = {},
        )
        PreferenceDropdown(
            title = "Dropdown",
            supportingText = "Options for dropdown",
            icon = CompoundIcons.Threads(),
            selectedOption = options.first(),
            options = options,
            onSelectOption = {},
            enabled = false
        )
    }
}
