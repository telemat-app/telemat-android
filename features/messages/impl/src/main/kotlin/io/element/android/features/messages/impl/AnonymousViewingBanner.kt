/*
 * Copyright (c) 2026 Seva.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text

/** Stays under the top bar for as long as the chat is viewed anonymously, see [AnonymousViewing]. */
@Composable
internal fun AnonymousViewingBanner(
    onMarkAsReadClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.textPrimary)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = CompoundIcons.VisibilityOff(),
            contentDescription = null,
            tint = ElementTheme.colors.iconOnSolidPrimary,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.screen_room_anonymous_title),
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textOnSolidPrimary,
            )
            Text(
                text = stringResource(R.string.screen_room_anonymous_content),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textOnSolidPrimary,
            )
        }
        Text(
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .clickable(role = Role.Button, onClick = onMarkAsReadClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            text = stringResource(R.string.screen_room_anonymous_mark_read),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textOnSolidPrimary,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun AnonymousViewingBannerPreview() = ElementPreview {
    AnonymousViewingBanner(onMarkAsReadClick = {})
}
