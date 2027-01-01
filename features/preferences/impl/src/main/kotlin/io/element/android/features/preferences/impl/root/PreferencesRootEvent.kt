/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import io.element.android.features.preferences.impl.TelematSettings

import android.net.Uri
import io.element.android.libraries.preferences.api.store.AccentColor

sealed interface PreferencesRootEvent {
    data object OnVersionInfoClick : PreferencesRootEvent
    data object ToggleOtherAccountsExpanded : PreferencesRootEvent
    data class SetTheme(val theme: ThemeOption) : PreferencesRootEvent
    data class SetAccentColor(val color: AccentColor) : PreferencesRootEvent
    data class SetPhotoGroups(val option: PhotoGroupOption) : PreferencesRootEvent
    data class SetSendVoiceTranscript(val enabled: Boolean) : PreferencesRootEvent
    data class SetServerTranscription(val enabled: Boolean) : PreferencesRootEvent
    data class SetTranscriptionLanguages(val languages: TelematSettings.Languages) : PreferencesRootEvent
    data class SetKeepDeleted(val isKept: Boolean) : PreferencesRootEvent
    data object EraseDeleted : PreferencesRootEvent
    data class SetUndoSend(val option: UndoSendOption) : PreferencesRootEvent
    data class SetAssistantAllowed(val isAllowed: Boolean) : PreferencesRootEvent
    data class SetAssistantLanguage(val code: String) : PreferencesRootEvent
    data class SetCallSummary(val isEnabled: Boolean) : PreferencesRootEvent
    data class RecoverWhatsAppMedia(val folder: Uri) : PreferencesRootEvent
}
