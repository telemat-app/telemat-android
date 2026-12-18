/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.transcription

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.EventId

/**
 * The text of a voice message, under its waveform, like Telegram's transcriptions, with "Edit and send" to put it in
 * the composer as a reply to the message.
 */
@Composable
internal fun VoiceTranscriptionView(
    transcription: Transcription,
    eventId: EventId?,
    modifier: Modifier = Modifier,
) {
    val (text, color) = when (transcription) {
        Transcription.Loading -> stringResource(R.string.screen_room_timeline_transcribing) to ElementTheme.colors.textSecondary
        is Transcription.Done -> if (transcription.text.isBlank()) {
            stringResource(R.string.screen_room_timeline_transcription_empty) to ElementTheme.colors.textSecondary
        } else {
            transcription.text to ElementTheme.colors.textPrimary
        }
        is Transcription.Failed -> stringResource(R.string.screen_room_timeline_transcription_failed) + "\n" + transcription.reason to
            ElementTheme.colors.textCriticalPrimary
    }
    val editAndSend = LocalEditAndSendTranscript.current
        ?.takeIf { eventId != null && transcription is Transcription.Done && transcription.text.isNotBlank() }
    Column(
        modifier = modifier
            .padding(top = 6.dp)
            .widthIn(max = 280.dp),
    ) {
        Text(
            text = text,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = color,
        )
        if (editAndSend != null && eventId != null) {
            // A link, so the message keeps its long press for the actions menu.
            val linkStyles = TextLinkStyles(style = SpanStyle(color = ElementTheme.colors.textSecondary))
            Text(
                text = buildAnnotatedString {
                    withLink(LinkAnnotation.Clickable(tag = "edit_and_send", styles = linkStyles) { editAndSend(eventId, text) }) {
                        append("Edit and send")
                    }
                },
                style = ElementTheme.typography.fontBodyXsMedium,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
