/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.roomlist.SyncStatus
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text

/**
 * Takes the place of the title while the room list isn't up to date, like Telegram's "Connecting…",
 * with when the last message arrived, so it's clear how fresh the list is.
 */
@Composable
internal fun SyncStatusTitle(
    status: SyncStatus,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (status.kind == SyncStatus.Kind.Connecting || status.kind == SyncStatus.Kind.Refreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                )
            } else if (status.kind == SyncStatus.Kind.JustRefreshed) {
                Icon(
                    imageVector = CompoundIcons.CheckCircleSolid(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSuccessPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
            // Shrinks rather than losing its end: the title shares the bar with the actions.
            BasicText(
                text = when (status.kind) {
                    SyncStatus.Kind.Offline -> stringResource(R.string.screen_roomlist_sync_offline)
                    SyncStatus.Kind.Refreshing -> stringResource(R.string.screen_roomlist_sync_refreshing)
                    SyncStatus.Kind.JustRefreshed -> stringResource(R.string.screen_roomlist_sync_up_to_date)
                    SyncStatus.Kind.UpToDate,
                    SyncStatus.Kind.Connecting -> stringResource(R.string.screen_roomlist_sync_connecting)
                },
                style = ElementTheme.typography.fontHeadingSmMedium.copy(color = ElementTheme.colors.textPrimary),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = ElementTheme.typography.fontHeadingSmMedium.fontSize),
            )
        }
        if (status.lastMessage != null) {
            Text(
                text = stringResource(R.string.screen_roomlist_sync_last_message, status.lastMessage),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun SyncStatusTitlePreview() = ElementPreview {
    SyncStatusTitle(status = SyncStatus(kind = SyncStatus.Kind.Connecting, lastMessage = "01:52"))
}
