/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import io.element.android.libraries.matrix.api.user.MatrixUser

sealed interface StartChatEvent {
    data class StartDM(val matrixUser: MatrixUser) : StartChatEvent
    data object CancelStartDM : StartChatEvent

    /** Only the people of one messenger, or of all of them with null. */
    data class SelectMessenger(val messenger: Messenger?) : StartChatEvent

    /** Opens the chat with someone, started on their messenger when there's none yet. */
    data class OpenPerson(val person: Person) : StartChatEvent

    /** Starts a chat on the selected messenger with the phone number or username typed. */
    data object StartWithTyped : StartChatEvent

    /** A new group on a messenger, rather than a chat with one person; or back to a chat. */
    data object StartGroup : StartChatEvent
    data object EndGroup : StartChatEvent

    /** Adds someone to the new group, or takes them off it. */
    data class ToggleMember(val person: Person) : StartChatEvent

    data object CreateGroup : StartChatEvent

    /** The user's own chat, like Telegram's "Saved messages". */
    data object OpenSavedMessages : StartChatEvent
}
