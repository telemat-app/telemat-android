/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.TelematSettings
import io.element.android.features.preferences.impl.account.PreferencesAccountState
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.features.preferences.impl.assistant.AssistantSettings
import io.element.android.features.preferences.impl.userstatus.UserStatusState
import io.element.android.features.preferences.impl.whatsappmedia.WhatsAppMediaRecoveryState
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.api.verification.VerificationCodes
import io.element.android.libraries.matrix.ui.components.switchaccount.OtherAccount
import io.element.android.libraries.preferences.api.store.AccentColor
import kotlinx.collections.immutable.ImmutableList

data class PreferencesRootState(
    val myUser: MatrixUser,
    val theme: ThemeOption,
    val messageTextSize: Int,
    val accentColor: AccentColor = AccentColor.DEFAULT,
    val photoGroups: PhotoGroupOption = PhotoGroupOption.Auto,
    /** What follows the account, for the background of chats; null in previews. */
    val accountSettings: AccountSettings? = null,
    val hasFavorites: suspend () -> Boolean = { true },
    val sendVoiceTranscript: Boolean = false,
    val serverTranscription: Boolean = false,
    val transcriptionLanguages: TelematSettings.Languages = TelematSettings.Languages(),
    val undoSend: UndoSendOption = UndoSendOption.Bridged,
    /** Null where the homeserver can't keep deleted messages. */
    val isKeepingDeleted: Boolean? = null,
    val assistant: AssistantSettings = AssistantSettings(),
    /** For the Accounts screen to reach the bridges: null until the session is read. */
    val bridgeAccess: BridgeAccess? = null,
    /** Whether the user is an admin of the homeserver, who can make invite links to it. */
    val canInviteToServer: Boolean = false,
    /** To verify another device; null while this one isn't verified itself. */
    val verificationCodes: VerificationCodes? = null,
    val preferencesAccountState: PreferencesAccountState,
    val availableThemeOptions: ImmutableList<ThemeOption>,
    val userStatusState: UserStatusState?,
    val version: String,
    val isMultiAccountEnabled: Boolean,
    val isOtherAccountsSectionExpanded: Boolean,
    val otherSessions: ImmutableList<OtherAccount>,
    val showAnalyticsSettings: Boolean,
    val showDeveloperSettings: Boolean,
    val showLabsItem: Boolean,
    val showLocationSettings: Boolean,
    val snackbarMessage: SnackbarMessage?,
    val whatsAppMediaRecovery: WhatsAppMediaRecoveryState = WhatsAppMediaRecoveryState.Idle,
    val eventSink: (PreferencesRootEvent) -> Unit,
)

enum class ThemeOption : DropdownOption {
    System {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_system)
    },

    Light {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_light)
    },

    Dark {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_dark)
    },

    Black {
        @Composable
        @ReadOnlyComposable
        override fun getText(): String = stringResource(R.string.theme_black)
    }
}
