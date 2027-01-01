/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.account.ManageAccountItems
import io.element.android.features.preferences.impl.account.ModerationItem
import io.element.android.features.preferences.impl.account.NotificationsAndBackupItems
import io.element.android.features.preferences.impl.account.ReportProblemItem
import io.element.android.features.preferences.impl.account.SignOutItems
import io.element.android.features.preferences.impl.accounts.AccountsDialog
import io.element.android.features.preferences.impl.assistant.AssistantSection
import io.element.android.features.preferences.impl.feedback.FeedbackDialog
import io.element.android.features.preferences.impl.invite.InviteDialog
import io.element.android.features.preferences.impl.transcription.ServerTranscriptionDialog
import io.element.android.features.preferences.impl.transcription.TranscriptionLanguagesDialog
import io.element.android.features.preferences.impl.transcription.summary
import io.element.android.features.preferences.impl.user.ShareContactBottomSheet
import io.element.android.features.preferences.impl.user.UserPreferences
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.features.preferences.impl.userstatus.UserStatusView
import io.element.android.features.preferences.impl.whatsappmedia.WhatsAppMediaRecoveryItem
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.coverage.ExcludeFromCoverage
import io.element.android.libraries.designsystem.components.async.AsyncActionIndicator
import io.element.android.libraries.designsystem.components.async.AsyncIndicator
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferenceDropdown
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.components.preferences.PreferenceSwitch
import io.element.android.libraries.designsystem.preview.ElementPreviewDark
import io.element.android.libraries.designsystem.preview.ElementPreviewLight
import io.element.android.libraries.designsystem.preview.PreviewWithLargeHeight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.emoji.api.picker.EmojiPickerRenderer
import io.element.android.libraries.emoji.api.picker.NoOpEmojiPickerRenderer
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.components.switchaccount.AccountSwitchSection
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.matrix.ui.verification.ShowVerificationCodeSheet
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList

@Composable
fun PreferencesRootView(
    state: PreferencesRootState,
    emojiPickerRenderer: EmojiPickerRenderer,
    onBackClick: () -> Unit,
    onAddAccountClick: () -> Unit,
    onSwitchToSession: (SessionId) -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenMessageTextSize: () -> Unit,
    onOpenLockScreenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onOpenMediaSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenLabs: () -> Unit,
    onEditProfileClick: (MatrixUser) -> Unit,
    onSecureBackupClick: () -> Unit,
    onManageAccountClick: (url: String) -> Unit,
    onLinkNewDeviceClick: () -> Unit,
    onOpenRageShake: () -> Unit,
    onModerationAndSafetyClick: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onSignOutClick: () -> Unit,
    onDeactivateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)

    Box(modifier = modifier) {
        // Include pref from other modules
        PreferencePage(
            onBackClick = onBackClick,
            title = stringResource(id = CommonStrings.common_settings),
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) {
            UserPreferences(
                modifier = Modifier
                    .testTag(TestTags.settingsUserProfile)
                    .clickable {
                        onEditProfileClick(state.myUser)
                    },
                matrixUser = state.myUser,
            )
            val bridgeAccess = state.bridgeAccess
            var showShareContact by rememberSaveable { mutableStateOf(false) }
            ListItem(
                content = { Text(stringResource(id = R.string.screen_share_contact_title)) },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.QrCode())),
                onClick = { showShareContact = true },
            )
            if (showShareContact) {
                ShareContactBottomSheet(
                    matrixUser = state.myUser,
                    onDismiss = { showShareContact = false },
                )
            }
            if (state.userStatusState != null) {
                UserStatusSection(
                    userStatusState = state.userStatusState,
                    emojiPickerRenderer = emojiPickerRenderer,
                )
            }
            if (state.isMultiAccountEnabled) {
                MultiAccountSection(
                    state = state,
                    onAddAccountClick = onAddAccountClick,
                    onSwitchToSession = onSwitchToSession,
                )
            }
            PreferenceCategory(title = stringResource(R.string.screen_settings_section_messengers)) {
                // Telemat: the messengers connected through the bridges, without a chat with each bridge's bot.
                var showAccounts by rememberSaveable { mutableStateOf(false) }
                ListItem(
                    content = { Text(stringResource(id = R.string.screen_settings_accounts)) },
                    supportingContent = { Text(stringResource(id = R.string.screen_settings_accounts_description)) },
                    leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Link())),
                    onClick = { showAccounts = true },
                )
                if (showAccounts && bridgeAccess != null) {
                    AccountsDialog(access = bridgeAccess, onDismiss = { showAccounts = false })
                }
                WhatsAppMediaRecoveryItem(
                    state = state.whatsAppMediaRecovery,
                    onFolderPick = { state.eventSink(PreferencesRootEvent.RecoverWhatsAppMedia(it)) },
                )
            }
            PreferenceCategory(title = stringResource(R.string.screen_settings_section_privacy)) {
                NotificationsAndBackupItems(
                    state = state.preferencesAccountState,
                    onOpenNotificationSettings = onOpenNotificationSettings,
                    onSecureBackupClick = onSecureBackupClick,
                )
                ListItem(
                    content = { Text(stringResource(id = CommonStrings.common_screen_lock)) },
                    leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Lock())),
                    onClick = onOpenLockScreenSettings,
                )
                ModerationItem(onModerationAndSafetyClick = onModerationAndSafetyClick)
                if (state.showLocationSettings) {
                    ListItem(
                        content = { Text(stringResource(id = CommonStrings.common_location_sharing)) },
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.LocationPin())),
                        onClick = onOpenLocationSettings,
                    )
                }
            }
            ChatsSection(
                state = state,
                onOpenMessageTextSize = onOpenMessageTextSize,
                onOpenMediaSettings = onOpenMediaSettings,
            )
            VoiceMessagesSection(state = state)
            AssistantSection(
                settings = state.assistant,
                onAllowedChange = { state.eventSink(PreferencesRootEvent.SetAssistantAllowed(it)) },
                onLanguageChange = { state.eventSink(PreferencesRootEvent.SetAssistantLanguage(it)) },
                onCallSummaryChange = { state.eventSink(PreferencesRootEvent.SetCallSummary(it)) },
            )
            PreferenceCategory(title = stringResource(R.string.screen_settings_section_account)) {
                ManageAccountItems(
                    state = state.preferencesAccountState,
                    onManageAccountClick = onManageAccountClick,
                    onLinkNewDeviceClick = onLinkNewDeviceClick,
                )
                // Telemat: with a code, which works also when a request doesn't get through.
                state.verificationCodes?.let { codes ->
                    var showCode by rememberSaveable { mutableStateOf(false) }
                    ListItem(
                        content = { Text("Verify another device") },
                        supportingContent = { Text("With a code you enter there") },
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Verified())),
                        onClick = { showCode = true },
                    )
                    if (showCode) ShowVerificationCodeSheet(codes = codes, onDismiss = { showCode = false })
                }
                // Telemat: for the server's admins, a link to make an account on it.
                if (state.canInviteToServer && bridgeAccess != null) {
                    var showInvite by rememberSaveable { mutableStateOf(false) }
                    ListItem(
                        content = { Text("Invite to Telemat") },
                        supportingContent = { Text("A link to make an account on this server") },
                        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserAdd())),
                        onClick = { showInvite = true },
                    )
                    if (showInvite) {
                        InviteDialog(access = bridgeAccess, onDismiss = { showInvite = false })
                    }
                }
            }
            PreferenceCategory(title = stringResource(R.string.screen_settings_section_help)) {
                var showWhatsSynced by rememberSaveable { mutableStateOf(false) }
                ListItem(
                    content = { Text("What's synced") },
                    supportingContent = { Text("Between your devices, and with your other messengers") },
                    leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Restart())),
                    onClick = { showWhatsSynced = true },
                )
                if (showWhatsSynced) WhatsSyncedSheet(onDismiss = { showWhatsSynced = false })
                // Telemat: bug reports and ideas, to the people who run the server.
                var showFeedback by rememberSaveable { mutableStateOf(false) }
                ListItem(
                    content = { Text("Report a bug or suggest a feature") },
                    leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.ChatProblem())),
                    onClick = { showFeedback = true },
                )
                if (showFeedback && bridgeAccess != null) {
                    FeedbackDialog(access = bridgeAccess, onDismiss = { showFeedback = false })
                }
                ReportProblemItem(state = state.preferencesAccountState, onOpenRageShake = onOpenRageShake)
                HelpItems(
                    state = state,
                    onOpenAbout = onOpenAbout,
                    onOpenAnalytics = onOpenAnalytics,
                    onOpenDeveloperSettings = onOpenDeveloperSettings,
                    onOpenLabs = onOpenLabs,
                )
            }
            HorizontalDivider()
            SignOutItems(
                state = state.preferencesAccountState,
                onSignOutClick = onSignOutClick,
                onDeactivateClick = onDeactivateClick,
            )
            // Version
            Footer(
                version = state.version,
                onClick = if (!state.showDeveloperSettings) {
                    { state.eventSink(PreferencesRootEvent.OnVersionInfoClick) }
                } else {
                    null
                }
            )
        }
        state.userStatusState?.let {
            UserStatusUpdateIndicator(it.updateStatusAction)
        }
    }
}

@Composable
private fun BoxScope.UserStatusUpdateIndicator(updateStatusAction: AsyncAction<Unit>) {
    AsyncActionIndicator(
        asyncAction = updateStatusAction,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding(),
        loading = { AsyncIndicator.Loading(text = stringResource(CommonStrings.common_saving)) },
        failure = { _ -> AsyncIndicator.Failure(text = stringResource(CommonStrings.common_failed)) },
    )
}

@Composable
private fun ColumnScope.UserStatusSection(
    userStatusState: UserStatusState,
    emojiPickerRenderer: EmojiPickerRenderer,
) {
    HorizontalDivider(
        thickness = 1.dp,
        color = ElementTheme.colors.bgSubtleSecondary,
    )
    UserStatusView(
        state = userStatusState,
        emojiPickerRenderer = emojiPickerRenderer,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.MultiAccountSection(
    state: PreferencesRootState,
    onAddAccountClick: () -> Unit,
    onSwitchToSession: (SessionId) -> Unit,
) {
    HorizontalDivider(
        thickness = 8.dp,
        color = ElementTheme.colors.bgSubtleSecondary,
    )
    AccountSwitchSection(
        otherAccounts = state.otherSessions,
        isExpanded = state.isOtherAccountsSectionExpanded,
        canAddAccount = true,
        onToggleExpand = { state.eventSink(PreferencesRootEvent.ToggleOtherAccountsExpanded) },
        onSelectAccount = onSwitchToSession,
        onAddAccountClick = onAddAccountClick,
    )
}

@Composable
private fun ChatsSection(
    state: PreferencesRootState,
    onOpenMessageTextSize: () -> Unit,
    onOpenMediaSettings: () -> Unit,
) {
    PreferenceCategory(
        title = stringResource(R.string.screen_settings_section_chats),
    ) {
        PreferenceDropdown(
            icon = CompoundIcons.DarkMode(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            title = stringResource(id = CommonStrings.common_appearance),
            selectedOption = state.theme,
            options = state.availableThemeOptions,
            onSelectOption = { themeOption ->
                state.eventSink(PreferencesRootEvent.SetTheme(themeOption))
            }
        )
        AccentColorItem(
            selected = state.accentColor,
            onSelect = { state.eventSink(PreferencesRootEvent.SetAccentColor(it)) },
        )
        state.accountSettings?.let {
            WallpaperItem(it)
            CalmItem(it, state.hasFavorites)
        }
        ListItem(
            content = { Text(stringResource(id = R.string.screen_settings_message_text_size_title)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.TextFormatting())),
            trailingContent = ListItemContent.Text(state.messageTextSize.toString()),
            onClick = onOpenMessageTextSize,
        )
        PreferenceDropdown(
            icon = CompoundIcons.Image(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            isSelectedOptionBelow = true,
            title = stringResource(id = R.string.screen_settings_photo_groups),
            selectedOption = state.photoGroups,
            options = PhotoGroupOption.entries.toImmutableList(),
            onSelectOption = { state.eventSink(PreferencesRootEvent.SetPhotoGroups(it)) },
        )
        PreferenceDropdown(
            icon = CompoundIcons.Send(),
            dropDownIcon = CompoundIcons.ChevronUpDown(),
            isSelectedOptionBelow = true,
            title = "Undo sending",
            supportingText = "A text waits 5 seconds before it goes, as other messengers can't always take it back.",
            selectedOption = state.undoSend,
            options = UndoSendOption.entries.toImmutableList(),
            onSelectOption = { state.eventSink(PreferencesRootEvent.SetUndoSend(it)) },
        )
        state.isKeepingDeleted?.let { KeepDeletedItems(isKept = it, eventSink = state.eventSink) }
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_media_upload_quality)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Files())),
            onClick = onOpenMediaSettings,
        )
    }
}

@Composable
private fun KeepDeletedItems(isKept: Boolean, eventSink: (PreferencesRootEvent) -> Unit) {
    var isErasing by remember { mutableStateOf(false) }
    if (isErasing) {
        ConfirmationDialog(
            title = "Delete all copies?",
            content = "What the deleted messages in your chats said will be gone. This can't be undone.",
            submitText = "Delete",
            destructiveSubmit = true,
            onSubmitClick = {
                isErasing = false
                eventSink(PreferencesRootEvent.EraseDeleted)
            },
            onDismiss = { isErasing = false },
        )
    }
    PreferenceSwitch(
        icon = CompoundIcons.Delete(),
        title = "Keep deleted messages",
        subtitle = "They still show as deleted, but “Show deleted message” in their menu shows what they said. Your server keeps the " +
            "copies, for you alone, and you see them on all your devices. Messages that disappear by a chat's timer aren't kept.",
        isChecked = isKept,
        onCheckedChange = { eventSink(PreferencesRootEvent.SetKeepDeleted(it)) },
    )
    ListItem(
        content = { Text("Delete all copies") },
        // Under the switch's texts.
        leadingContent = ListItemContent.Custom { Spacer(Modifier.size(24.dp)) },
        style = ListItemStyle.Destructive,
        onClick = { isErasing = true },
    )
}

@Composable
private fun VoiceMessagesSection(state: PreferencesRootState) {
    PreferenceCategory(
        title = stringResource(R.string.screen_settings_section_voice),
    ) {
        // Turning on either sends audio to the server unencrypted, so it's asked first.
        var askServerTranscription by remember { mutableStateOf<PreferencesRootEvent?>(null) }
        ListItem(
            content = { Text(stringResource(id = R.string.screen_settings_server_transcription)) },
            supportingContent = {
                Text(
                    stringResource(
                        id = if (state.serverTranscription) {
                            R.string.screen_settings_server_transcription_on
                        } else {
                            R.string.screen_settings_server_transcription_off
                        }
                    )
                )
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Cloud())),
            trailingContent = ListItemContent.Switch(checked = state.serverTranscription),
            onClick = {
                if (state.serverTranscription) {
                    state.eventSink(PreferencesRootEvent.SetServerTranscription(false))
                } else {
                    askServerTranscription = PreferencesRootEvent.SetServerTranscription(true)
                }
            },
        )
        ListItem(
            content = { Text(stringResource(id = R.string.screen_settings_send_voice_transcript)) },
            supportingContent = { Text(stringResource(id = R.string.screen_settings_send_voice_transcript_description)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.MicOn())),
            trailingContent = ListItemContent.Switch(checked = state.sendVoiceTranscript),
            onClick = {
                val event = PreferencesRootEvent.SetSendVoiceTranscript(!state.sendVoiceTranscript)
                if (event.enabled && !state.serverTranscription) askServerTranscription = event else state.eventSink(event)
            },
        )
        var editLanguages by remember { mutableStateOf(false) }
        ListItem(
            content = { Text("Transcription languages") },
            supportingContent = { Text(state.transcriptionLanguages.summary()) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Translate())),
            onClick = { editLanguages = true },
        )
        if (editLanguages) {
            TranscriptionLanguagesDialog(
                languages = state.transcriptionLanguages,
                onSave = {
                    editLanguages = false
                    state.eventSink(PreferencesRootEvent.SetTranscriptionLanguages(it))
                },
                onDismiss = { editLanguages = false },
            )
        }
        askServerTranscription?.let { event ->
            ServerTranscriptionDialog(
                onConfirm = {
                    askServerTranscription = null
                    state.eventSink(event)
                },
                onDismiss = { askServerTranscription = null },
            )
        }
    }
}

@Composable
private fun ColumnScope.HelpItems(
    state: PreferencesRootState,
    onOpenAbout: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenLabs: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
) {
    if (state.showAnalyticsSettings) {
        ListItem(
            content = { Text(stringResource(id = CommonStrings.common_analytics)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Chart())),
            onClick = onOpenAnalytics,
        )
    }
    if (state.showLabsItem) {
        ListItem(
            content = { Text(stringResource(id = R.string.screen_labs_title)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Labs())),
            onClick = onOpenLabs,
        )
    }
    ListItem(
        content = { Text(stringResource(id = CommonStrings.common_about)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Info())),
        onClick = onOpenAbout,
    )
    // Put developer settings at the end, so nothing bad happens if the user clicks 8 times to enable the entry
    AnimatedVisibility(
        visible = state.showDeveloperSettings,
    ) {
        DeveloperPreferencesView(onOpenDeveloperSettings)
    }
}

@Composable
private fun ColumnScope.Footer(
    version: String,
    onClick: (() -> Unit)?,
) {
    Text(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .clickable(enabled = onClick != null, onClick = onClick ?: {})
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        textAlign = TextAlign.Center,
        text = version,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@Composable
private fun DeveloperPreferencesView(onOpenDeveloperSettings: () -> Unit) {
    ListItem(
        content = { Text(stringResource(id = CommonStrings.common_developer_options)) },
        leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Code())),
        onClick = onOpenDeveloperSettings
    )
}

@PreviewWithLargeHeight
@Composable
internal fun PreferencesRootViewLightPreview(@PreviewParameter(PreferencesRootStatePreviewParam::class) state: PreferencesRootState) =
    ElementPreviewLight(
        drawableFallbackForImages = CommonDrawables.sample_avatar,
    ) { ContentToPreview(state) }

@PreviewWithLargeHeight
@Composable
internal fun PreferencesRootViewDarkPreview(@PreviewParameter(PreferencesRootStatePreviewParam::class) state: PreferencesRootState) =
    ElementPreviewDark(
        drawableFallbackForImages = CommonDrawables.sample_avatar,
    ) { ContentToPreview(state) }

@ExcludeFromCoverage
@Composable
private fun ContentToPreview(state: PreferencesRootState) {
    PreferencesRootView(
        state = state,
        emojiPickerRenderer = NoOpEmojiPickerRenderer,
        onBackClick = {},
        onAddAccountClick = {},
        onSwitchToSession = {},
        onOpenAnalytics = {},
        onOpenDeveloperSettings = {},
        onOpenLocationSettings = {},
        onOpenMediaSettings = {},
        onOpenLabs = {},
        onOpenAbout = {},
        onOpenMessageTextSize = {},
        onOpenLockScreenSettings = {},
        onEditProfileClick = {},
        onSecureBackupClick = {},
        onManageAccountClick = {},
        onLinkNewDeviceClick = {},
        onOpenRageShake = {},
        onModerationAndSafetyClick = {},
        onOpenNotificationSettings = {},
        onSignOutClick = {},
        onDeactivateClick = {},
    )
}
