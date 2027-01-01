/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import io.element.android.features.messages.impl.actionlist.model.TimelineItemAction
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.user.MatrixUser

sealed interface MessagesEvent {
    data class HandleAction(val action: TimelineItemAction, val event: TimelineItem.Event) : MessagesEvent
    data class ToggleReaction(val emoji: String, val eventOrTransactionId: EventOrTransactionId) : MessagesEvent
    data class InviteDialogDismissed(val action: InviteDialogAction) : MessagesEvent
    data class OnUserClicked(val user: MatrixUser) : MessagesEvent
    data class ConfirmRedact(val reason: String?) : MessagesEvent
    data object CancelRedact : MessagesEvent

    /** From the room's quick menu: mute the room, or unmute it. */
    data object ToggleMute : MessagesEvent
    data object StopLiveLocationShare : MessagesEvent
    data object ShowLiveLocationShare : MessagesEvent
    data object MarkAsFullyReadAndExit : MessagesEvent
    data object ConfirmSelectionAction : MessagesEvent

    /** Save the selected messages' files to the device. */
    data object SaveSelection : MessagesEvent

    /** Mark the chat as read after all, see [AnonymousViewing]. */
    data object EndAnonymousViewing : MessagesEvent

    /** A voice or video message's transcription into the composer, as a reply to it, to correct and send. */
    data class EditAndSendTranscript(val eventId: EventId, val text: String) : MessagesEvent
}

enum class InviteDialogAction {
    Cancel,
    Invite,
}
