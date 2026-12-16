/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.startchat.api.ConfirmingStartDmWithMatrixUser
import io.element.android.features.startchat.impl.R
import io.element.android.libraries.androidutils.ui.hideKeyboardAndAwaitAnimation
import io.element.android.libraries.designsystem.components.async.AsyncActionView
import io.element.android.libraries.designsystem.components.async.AsyncActionViewDefaults
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.icons.CompoundDrawables
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.utils.scaffoldScrollableContentInsets
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.ui.components.CreateDmConfirmationBottomSheet
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.launch

@Composable
fun StartChatView(
    state: StartChatState,
    onCloseClick: () -> Unit,
    onNewRoomClick: () -> Unit,
    onOpenDM: (RoomId) -> Unit,
    onInviteFriendsClick: () -> Unit,
    onJoinByAddressClick: () -> Unit,
    onRoomDirectorySearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxWidth(),
        topBar = {
            if (!state.userListState.isSearchActive) {
                val isGroup = state.newMessage.group != null
                CreateRoomRootViewTopBar(
                    title = if (isGroup) "New group" else stringResource(id = CommonStrings.action_start_chat),
                    onCloseClick = if (isGroup) ({ state.eventSink(StartChatEvent.EndGroup) }) else onCloseClick,
                )
            }
        },
        contentWindowInsets = scaffoldScrollableContentInsets,
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val view = LocalView.current
            BackHandler(enabled = state.newMessage.group != null) { state.eventSink(StartChatEvent.EndGroup) }

            // Telemat: a new message on any messenger, with the frequent people first.
            NewMessageBody(
                state = state,
                onOpenMatrixUser = {
                    coroutineScope.launch {
                        view.hideKeyboardAndAwaitAnimation()
                        state.eventSink(StartChatEvent.StartDM(it))
                    }
                },
                onNewMatrixGroup = onNewRoomClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CreateRoomActions(
                    state = state,
                    onNewRoomClick = onNewRoomClick,
                    onInvitePeopleClick = onInviteFriendsClick,
                    onJoinByAddressClick = onJoinByAddressClick,
                    onRoomDirectorySearchClick = onRoomDirectorySearchClick,
                )
            }
        }
    }

    AsyncActionView(
        async = state.newMessage.opening,
        progressDialog = {
            AsyncActionViewDefaults.ProgressDialog(progressText = stringResource(CommonStrings.common_starting_chat))
        },
        onSuccess = { onOpenDM(it) },
        errorMessage = { it.message ?: stringResource(R.string.screen_start_chat_error_starting_chat) },
        onErrorDismiss = { state.eventSink(StartChatEvent.CancelStartDM) },
    )

    AsyncActionView(
        async = state.startDmAction,
        progressDialog = {
            AsyncActionViewDefaults.ProgressDialog(
                progressText = stringResource(CommonStrings.common_starting_chat),
            )
        },
        onSuccess = { onOpenDM(it) },
        errorMessage = { stringResource(R.string.screen_start_chat_error_starting_chat) },
        onRetry = {
            state.userListState.selectedUsers.firstOrNull()
                ?.let { state.eventSink(StartChatEvent.StartDM(it)) }
            // Cancel start DM if there is no more selected user (should not happen)
                ?: state.eventSink(StartChatEvent.CancelStartDM)
        },
        onErrorDismiss = { state.eventSink(StartChatEvent.CancelStartDM) },
        confirmationDialog = { data ->
            if (data is ConfirmingStartDmWithMatrixUser) {
                CreateDmConfirmationBottomSheet(
                    matrixUser = data.matrixUser,
                    isUserIdentityUnknown = data.isUserIdentityUnknown,
                    onSendInvite = {
                        state.eventSink(StartChatEvent.StartDM(data.matrixUser))
                    },
                    onDismiss = {
                        state.eventSink(StartChatEvent.CancelStartDM)
                    },
                )
            }
        },
    )
}

@Composable
private fun CreateRoomRootViewTopBar(
    title: String,
    onCloseClick: () -> Unit,
) {
    TopAppBar(
        titleStr = title,
        navigationIcon = {
            BackButton(
                imageVector = CompoundIcons.Close(),
                onClick = onCloseClick,
            )
        }
    )
}

@Composable
private fun CreateRoomActionButton(
    @DrawableRes iconRes: Int,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clickable { onClick() }
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(24.dp),
            tint = ElementTheme.colors.iconSecondary,
            resourceId = iconRes,
            contentDescription = null,
        )
        Text(
            text = text,
            style = ElementTheme.typography.fontBodyLgRegular,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun StartChatViewPreview(@PreviewParameter(StartChatStatePreviewParam::class) state: StartChatState) =
    ElementPreview {
        StartChatView(
            state = state,
            onCloseClick = {},
            onNewRoomClick = {},
            onOpenDM = {},
            onJoinByAddressClick = {},
            onInviteFriendsClick = {},
            onRoomDirectorySearchClick = {},
        )
    }

/** What else can be started: a group, a public room, a room by its address, or inviting friends. */
@Composable
private fun CreateRoomActions(
    state: StartChatState,
    onNewRoomClick: () -> Unit,
    onInvitePeopleClick: () -> Unit,
    onJoinByAddressClick: () -> Unit,
    onRoomDirectorySearchClick: () -> Unit,
) {
    Column {
        CreateRoomActionButton(
            iconRes = CompoundDrawables.ic_compound_plus,
            text = "New group",
            // On a messenger when one is connected; else Element's own new room, on Matrix.
            onClick = {
                if (state.newMessage.messengers.any { !it.isMatrix }) state.eventSink(StartChatEvent.StartGroup) else onNewRoomClick()
            },
        )
        CreateRoomActionButton(
            iconRes = CompoundDrawables.ic_compound_list_bulleted,
            text = stringResource(id = R.string.screen_room_directory_search_title),
            onClick = onRoomDirectorySearchClick,
        )
        CreateRoomActionButton(
            iconRes = CompoundDrawables.ic_compound_room,
            text = stringResource(R.string.screen_start_chat_join_room_by_address_action),
            onClick = onJoinByAddressClick,
        )
        CreateRoomActionButton(
            iconRes = CompoundDrawables.ic_compound_share_android,
            text = stringResource(id = CommonStrings.action_invite_friends_to_app, state.applicationName),
            onClick = onInvitePeopleClick,
        )
    }
}
