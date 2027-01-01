/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.api.telemat.describeUntil
import io.element.android.libraries.matrix.ui.calm.CalmSheet
import io.element.android.libraries.matrix.ui.calm.LocalCalm

/** Focus, groups together, the evening and a quieter chat list. */
@Composable
internal fun CalmItem(settings: AccountSettings, hasFavorites: suspend () -> Boolean) {
    val values by settings.flow.collectAsState()
    val state = LocalCalm.current
    var isOpen by remember { mutableStateOf(false) }
    val isOn = values.calm.run { dots || hidePreviews || evening != null || digest.isNotEmpty() }
    ListItem(
        content = { Text("Calm") },
        supportingContent = {
            Text(if (state.isFocused) "Focus ${describeUntil(state.focusUntil)}" else "Focus, evening mode, fewer notifications")
        },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Spotlight())),
        trailingContent = if (isOn || state.isFocused) ListItemContent.Text("On") else null,
        onClick = { isOpen = true },
    )
    if (isOpen) CalmSheet(settings = settings, hasFavorites = hasFavorites, onDismiss = { isOpen = false })
}
