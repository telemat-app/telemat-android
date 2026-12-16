/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.transcription

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import io.element.android.features.messages.impl.R
import io.element.android.features.preferences.impl.transcription.ServerTranscriptionDialog
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.dialogs.TextFieldDialog
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.launch

/**
 * The room screen's transcription dialogs: turning on server transcription when "Transcribe" needs it, and the text
 * of a voice message just sent, to check before it's sent after it.
 */
@Composable
fun TranscriptionConsent(transcriber: VoiceTranscriber) {
    val pending by transcriber.pendingConsentFlow.collectAsState()
    val draft by transcriber.draftFlow.collectAsState()
    val scope = rememberCoroutineScope()
    if (pending != null) {
        ServerTranscriptionDialog(
            onConfirm = { scope.launch { transcriber.answerConsent(true) } },
            onDismiss = { scope.launch { transcriber.answerConsent(false) } },
        )
    }
    when (val current = draft) {
        null -> Unit
        TranscriptDraft.Loading -> ProgressDialog(
            text = stringResource(R.string.screen_room_voice_transcript_loading),
            showCancelButton = true,
            onDismissRequest = { scope.launch { transcriber.answerDraft(null) } },
        )
        is TranscriptDraft.Ready -> TextFieldDialog(
            title = stringResource(R.string.screen_room_voice_transcript_title),
            content = stringResource(R.string.screen_room_voice_transcript_content),
            value = current.text,
            placeholder = null,
            autoSelectOnDisplay = false,
            minLines = 3,
            maxLines = 10,
            submitText = stringResource(CommonStrings.action_send),
            validation = { !it.isNullOrBlank() },
            onSubmit = { text -> scope.launch { transcriber.answerDraft(text) } },
            onDismissRequest = { scope.launch { transcriber.answerDraft(null) } },
        )
        is TranscriptDraft.Failed -> ErrorDialog(
            content = current.reason?.let { stringResource(R.string.screen_room_voice_transcript_failed, it) }
                ?: stringResource(R.string.screen_room_timeline_transcription_empty),
            onSubmit = { scope.launch { transcriber.answerDraft(null) } },
        )
    }
}
