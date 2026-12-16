/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.transcription

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.element.android.features.preferences.impl.R
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog

/**
 * Asks before turning on server transcription (Settings, a message's "Transcribe", a call), saying plainly that the
 * audio leaves end-to-end encryption.
 */
@Composable
fun ServerTranscriptionDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = stringResource(R.string.server_transcription_dialog_title),
        content = stringResource(R.string.server_transcription_dialog_content),
        submitText = stringResource(R.string.server_transcription_dialog_submit),
        onSubmitClick = onConfirm,
        onDismiss = onDismiss,
    )
}
