/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.account

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.ui.strings.CommonStrings

/** The account itself, and the other devices signed in to it. */
@Composable
internal fun ManageAccountItems(
    state: PreferencesAccountState,
    onManageAccountClick: (url: String) -> Unit,
    onLinkNewDeviceClick: () -> Unit,
) {
    state.accountManagementUrl?.let { url ->
        ListItem(
            content = { Text(stringResource(id = CommonStrings.action_manage_account_and_devices)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserProfile())),
            trailingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.PopOut())),
            onClick = { onManageAccountClick(url) },
        )
    }
    if (state.showLinkNewDevice) {
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_link_new_device)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Devices())),
            onClick = onLinkNewDeviceClick,
        )
    }
}

@Composable
internal fun NotificationsAndBackupItems(
    state: PreferencesAccountState,
    onOpenNotificationSettings: () -> Unit,
    onSecureBackupClick: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(id = R.string.screen_notification_settings_title)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Notifications())),
        onClick = onOpenNotificationSettings,
    )
    if (state.showSecureBackup) {
        ListItem(
            content = { Text(stringResource(id = R.string.screen_settings_backup)) },
            supportingContent = { Text(stringResource(id = R.string.screen_settings_backup_description)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Key())),
            trailingContent = ListItemContent.Badge.takeIf { state.showSecureBackupBadge },
            onClick = onSecureBackupClick,
        )
    }
}

@Composable
internal fun ModerationItem(
    onModerationAndSafetyClick: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(id = CommonStrings.common_moderation_and_safety)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Admin())),
        onClick = onModerationAndSafetyClick,
    )
}

/** A bug report with the app's logs. */
@Composable
internal fun ReportProblemItem(
    state: PreferencesAccountState,
    onOpenRageShake: () -> Unit,
) {
    if (state.canReportBug) {
        ListItem(
            // Telemat: told apart from "Report a bug or suggest a feature" above it, which is a message to the people of the server.
            content = { Text("Send the app's logs") },
            supportingContent = { Text("When something went wrong just now") },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.ChatProblem())),
            onClick = onOpenRageShake,
        )
    }
}

@Composable
internal fun SignOutItems(
    state: PreferencesAccountState,
    onSignOutClick: () -> Unit,
    onDeactivateClick: () -> Unit,
) {
    ListItem(
        content = { Text(stringResource(id = CommonStrings.action_signout)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Leave())),
        style = ListItemStyle.Destructive,
        onClick = onSignOutClick,
    )
    if (state.canDeactivateAccount) {
        ListItem(
            content = { Text(stringResource(id = CommonStrings.action_delete_account)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Delete())),
            style = ListItemStyle.Destructive,
            onClick = onDeactivateClick,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun PreferencesAccountViewPreview(@PreviewParameter(PreferencesAccountStatePreviewParam::class) state: PreferencesAccountState) =
    ElementPreview {
        Column {
            ManageAccountItems(state = state, onManageAccountClick = {}, onLinkNewDeviceClick = {})
            NotificationsAndBackupItems(state = state, onOpenNotificationSettings = {}, onSecureBackupClick = {})
            ModerationItem(onModerationAndSafetyClick = {})
            ReportProblemItem(state = state, onOpenRageShake = {})
            SignOutItems(state = state, onSignOutClick = {}, onDeactivateClick = {})
        }
    }
