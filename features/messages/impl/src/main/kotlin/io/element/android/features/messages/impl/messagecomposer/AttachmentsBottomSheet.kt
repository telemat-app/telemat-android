/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.telemat.LocalTelematChat
import io.element.android.libraries.androidutils.ui.hideKeyboard
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AttachmentsBottomSheet(
    state: MessageComposerState,
    onSendLocationClick: () -> Unit,
    onCreatePollClick: () -> Unit,
    enableTextFormatting: Boolean,
    modifier: Modifier = Modifier,
) {
    val localView = LocalView.current
    var isVisible by rememberSaveable { mutableStateOf(state.showAttachmentSourcePicker) }

    BackHandler(enabled = isVisible) {
        isVisible = false
    }

    LaunchedEffect(state.showAttachmentSourcePicker) {
        isVisible = if (state.showAttachmentSourcePicker) {
            // We need to use this instead of `LocalFocusManager.clearFocus()` to hide the keyboard when focus is on an Android View
            localView.hideKeyboard()
            true
        } else {
            false
        }
    }
    // Send 'DismissAttachmentMenu' event when the bottomsheet was just hidden
    LaunchedEffect(isVisible) {
        if (!isVisible) {
            state.eventSink(MessageComposerEvent.DismissAttachmentMenu)
        }
    }

    if (isVisible) {
        ModalBottomSheet(
            modifier = modifier,
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            onDismissRequest = { isVisible = false },
            scrollable = false,
        ) {
            AttachmentSourcePickerMenu(
                state = state,
                enableTextFormatting = enableTextFormatting,
                onSendLocationClick = onSendLocationClick,
                onCreatePollClick = onCreatePollClick,
            )
        }
    }
}

/**
 * Like Telegram's attachment menu: the recent photos and videos, to pick from straight away, and the other kinds of
 * attachment in a row of tabs below them.
 */
@Composable
private fun AttachmentSourcePickerMenu(
    state: MessageComposerState,
    onSendLocationClick: () -> Unit,
    onCreatePollClick: () -> Unit,
    enableTextFormatting: Boolean,
) {
    Column(
        modifier = Modifier
            .navigationBarsPadding()
            .imePadding()
    ) {
        RecentMediaGrid(
            onCameraClick = { state.eventSink(MessageComposerEvent.PickAttachmentSource.PhotoFromCamera) },
            onSend = { uris -> state.eventSink(MessageComposerEvent.PickAttachmentSource.Media(uris)) },
            modifier = Modifier.heightIn(max = 440.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            AttachmentTab(CompoundIcons.Image(), stringResource(R.string.screen_room_attachment_tab_gallery)) {
                state.eventSink(MessageComposerEvent.PickAttachmentSource.FromGallery)
            }
            AttachmentTab(CompoundIcons.Attachment(), stringResource(R.string.screen_room_attachment_tab_file)) {
                state.eventSink(MessageComposerEvent.PickAttachmentSource.FromFiles)
            }
            if (state.canShareLocation) {
                AttachmentTab(CompoundIcons.LocationPin(), stringResource(R.string.screen_room_attachment_tab_location)) {
                    state.eventSink(MessageComposerEvent.PickAttachmentSource.Location)
                    onSendLocationClick()
                }
            }
            AttachmentTab(CompoundIcons.Polls(), stringResource(R.string.screen_room_attachment_tab_poll)) {
                state.eventSink(MessageComposerEvent.PickAttachmentSource.Poll)
                onCreatePollClick()
            }
            AttachmentTab(CompoundIcons.VideoCallSolid(), stringResource(R.string.screen_room_attachment_tab_video_message)) {
                state.eventSink(MessageComposerEvent.PickAttachmentSource.VideoMessage)
            }
            AttachmentTab(CompoundIcons.VideoCall(), stringResource(R.string.screen_room_attachment_tab_video)) {
                state.eventSink(MessageComposerEvent.PickAttachmentSource.VideoFromCamera)
            }
            LocalTelematChat.current?.let { chat ->
                AttachmentTab(CompoundIcons.Chat(), "Quick replies") {
                    state.eventSink(MessageComposerEvent.DismissAttachmentMenu)
                    chat.quickReplies.isShown.value = true
                }
            }
            if (enableTextFormatting) {
                AttachmentTab(CompoundIcons.TextFormatting(), stringResource(R.string.screen_room_attachment_tab_formatting)) {
                    state.eventSink(MessageComposerEvent.ToggleTextFormatting(enabled = true))
                }
            }
        }
    }
}

@Composable
private fun AttachmentTab(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp))
        Text(text = label, style = ElementTheme.typography.fontBodySmMedium, color = ElementTheme.colors.textSecondary)
    }
}

@PreviewsDayNight
@Composable
internal fun AttachmentsBottomSheetPreview() = ElementPreview(fillMaxSize = true) {
    AttachmentsBottomSheet(
        state = aMessageComposerState(
            canShareLocation = true,
            showAttachmentSourcePicker = true,
        ),
        onSendLocationClick = {},
        onCreatePollClick = {},
        enableTextFormatting = true,
    )
}
