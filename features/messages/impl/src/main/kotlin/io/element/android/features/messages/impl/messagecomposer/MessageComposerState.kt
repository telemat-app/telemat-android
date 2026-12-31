/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import io.element.android.features.messages.impl.attachments.tray.AttachedMedia
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.emoji.api.picker.EmojiPickerState
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.textcomposer.mentions.ResolvedSuggestion
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.wysiwyg.display.TextDisplay
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Stable
data class MessageComposerState(
    val textEditorState: TextEditorState,
    val isFullScreen: Boolean,
    val mode: MessageComposerMode,
    val isInThreadTimeline: Boolean,
    val showAttachmentSourcePicker: Boolean,
    val emojiPickerState: ComposerEmojiPickerState,
    val showTextFormatting: Boolean,
    val canShareLocation: Boolean,
    val suggestions: ImmutableList<ResolvedSuggestion>,
    val resolveMentionDisplay: (String, String) -> TextDisplay,
    val resolveAtRoomMentionDisplay: () -> TextDisplay,
    val slashCommandAction: AsyncAction<Unit>,
    val eventSink: (MessageComposerEvent) -> Unit,
    val showVideoMessageRecorder: Boolean = false,
    // Set while the recorder was opened by holding the record button: it records until the button is released.
    val videoNoteHold: VideoNoteHold? = null,
    // How far the finger holding the record button moved, in pixels, to move the recorder's controls with it.
    val videoNoteDragX: Float = 0f,
    val videoNoteDragY: Float = 0f,
    // A voice message is being recorded while the record button is held.
    val isVoiceHold: Boolean = false,
    // The room's scheduled messages, soonest first.
    val scheduledMessages: ImmutableList<ScheduledMessage> = persistentListOf(),
    // Recorded video messages being made ready to send, until they show in the timeline.
    val sendingVideoMessages: ImmutableList<SendingVideoMessage> = persistentListOf(),
    val attachments: ImmutableList<AttachedMedia> = persistentListOf(),
    val preparingAttachments: ImmutableList<AttachedMedia> = persistentListOf(),
)

/** A recorded video message on its way to the timeline: [frame] is its first frame, once read. */
data class SendingVideoMessage(
    val id: Long,
    val frame: ImageBitmap? = null,
)

sealed interface ComposerEmojiPickerState {
    data object Hidden : ComposerEmojiPickerState
    data object Loading : ComposerEmojiPickerState
    data class Shown(val state: EmojiPickerState) : ComposerEmojiPickerState
}

/** Where a video message recorded by holding the record button stands, like in Telegram. */
enum class VideoNoteHold {
    Holding,
    // The finger slid up to the lock: recording goes on without holding the button.
    Locked,
    ReleasedToSend,
    ReleasedToCancel,
}
