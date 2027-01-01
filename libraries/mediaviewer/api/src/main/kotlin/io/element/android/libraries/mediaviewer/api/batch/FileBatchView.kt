/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.api.batch

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.ProgressDialogType
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.dialogs.RetryDialog
import io.element.android.libraries.mediaviewer.api.R
import io.element.android.libraries.ui.strings.CommonStrings

/** The dialogs of sharing or saving several files; nothing while it isn't going on. */
@Composable
fun FileBatchView(state: FileBatchState) {
    when (val step = state.step) {
        FileBatchStep.Idle -> Unit
        is FileBatchStep.Downloading -> ProgressDialog(
            text = stringResource(R.string.file_batch_downloading, step.current, step.total),
            type = ProgressDialogType.Determinate(step.progress),
            showCancelButton = true,
            onDismissRequest = { state.eventSink(FileBatchEvent.Cancel) },
        )
        is FileBatchStep.SomeFailed -> if (step.failed == step.total) {
            RetryDialog(
                content = stringResource(R.string.file_batch_all_failed),
                onRetry = { state.eventSink(FileBatchEvent.Retry) },
                onDismiss = { state.eventSink(FileBatchEvent.Cancel) },
            )
        } else {
            ConfirmationDialog(
                content = pluralStringResource(R.plurals.file_batch_failed, step.failed, step.failed, step.total),
                submitText = stringResource(CommonStrings.action_try_again),
                thirdButtonText = stringResource(R.string.file_batch_go_on),
                onSubmitClick = { state.eventSink(FileBatchEvent.Retry) },
                onThirdButtonClick = { state.eventSink(FileBatchEvent.GoOnWithoutFailed) },
                onDismiss = { state.eventSink(FileBatchEvent.Cancel) },
            )
        }
        is FileBatchStep.ReadyToShare -> {
            val context = LocalContext.current
            LifecycleResumeEffect(step) {
                context.startActivity(step.intent)
                state.eventSink(FileBatchEvent.Shared)
                onPauseOrDispose {}
            }
        }
    }
}
