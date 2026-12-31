/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.net.Uri
import io.element.android.libraries.textcomposer.mentions.ResolvedSuggestion
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.Suggestion
import io.element.android.libraries.textcomposer.model.VideoNoteEvent
import java.io.File

sealed interface MessageComposerEvent {
    data object ToggleFullScreenState : MessageComposerEvent
    data object SendMessage : MessageComposerEvent
    /** Has the homeserver send the composed text at [sendAtMillis], like Telegram's scheduled messages. */
    data class ScheduleMessage(val sendAtMillis: Long) : MessageComposerEvent
    data class CancelScheduledMessage(val delayId: String) : MessageComposerEvent
    data class SendScheduledMessageNow(val delayId: String) : MessageComposerEvent
    data class EditScheduledMessage(val delayId: String, val body: String, val sendAtMillis: Long) : MessageComposerEvent
    data class OpenAttachment(val id: String) : MessageComposerEvent
    data class RemoveAttachment(val id: String) : MessageComposerEvent
    data object RemoveAllAttachments : MessageComposerEvent
    data object CancelSendingAttachments : MessageComposerEvent
    data class SendUri(val uri: Uri) : MessageComposerEvent
    data object CloseSpecialMode : MessageComposerEvent
    data class SetMode(val composerMode: MessageComposerMode) : MessageComposerEvent
    data object AddAttachment : MessageComposerEvent
    data object DismissAttachmentMenu : MessageComposerEvent
    data object OpenEmojiPicker : MessageComposerEvent
    data object DismissEmojiPicker : MessageComposerEvent
    data object DeleteBackward : MessageComposerEvent
    data class InsertEmoji(val emoji: String) : MessageComposerEvent

    /** Text into the composer where the cursor is, e.g. a transcription to correct and send. */
    data class InsertText(val text: String) : MessageComposerEvent
    sealed interface PickAttachmentSource : MessageComposerEvent {
        data object FromGallery : PickAttachmentSource

        /** Photos and videos picked from the attachment menu's recent ones. */
        data class Media(val uris: List<android.net.Uri>) : PickAttachmentSource
        data object FromFiles : PickAttachmentSource
        data object PhotoFromCamera : PickAttachmentSource
        data object VideoFromCamera : PickAttachmentSource
        data object VideoMessage : PickAttachmentSource
        data object Location : PickAttachmentSource
        data object Poll : PickAttachmentSource
    }

    data class ToggleTextFormatting(val enabled: Boolean) : MessageComposerEvent
    data class Error(val error: Throwable) : MessageComposerEvent
    data class TypingNotice(val isTyping: Boolean) : MessageComposerEvent
    data class SuggestionReceived(val suggestion: Suggestion?) : MessageComposerEvent
    data class InsertSuggestion(val resolvedSuggestion: ResolvedSuggestion) : MessageComposerEvent
    data object SaveDraft : MessageComposerEvent
    data object ClearSlashError : MessageComposerEvent
    data class SendVideoMessage(val file: File) : MessageComposerEvent
    data object DismissVideoMessageRecorder : MessageComposerEvent
    data class VideoNote(val event: VideoNoteEvent) : MessageComposerEvent
}
