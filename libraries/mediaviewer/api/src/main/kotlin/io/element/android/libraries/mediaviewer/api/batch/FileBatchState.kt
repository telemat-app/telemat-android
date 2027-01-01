/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.api.batch

import android.content.Intent
import io.element.android.libraries.matrix.api.media.MediaSource

/** A file of a message, to be shared or saved with others. */
data class BatchFile(
    val source: MediaSource,
    val name: String,
    val mimeType: String,
)

enum class FileBatchTarget {
    /** Another app, chosen once for all the files. */
    Share,

    /** The device's downloads. */
    Save,
}

/** Sharing or saving several files at once: they're downloaded one by one, then handed over together. */
data class FileBatchState(
    val step: FileBatchStep,
    val eventSink: (FileBatchEvent) -> Unit,
)

sealed interface FileBatchStep {
    data object Idle : FileBatchStep

    /** @property current the number of the file being downloaded, from 1. */
    data class Downloading(val current: Int, val total: Int, val progress: Float) : FileBatchStep

    data class SomeFailed(val failed: Int, val total: Int) : FileBatchStep

    /** Waits for the screen to be in front: an app in the background can't open another one. */
    data class ReadyToShare(val intent: Intent) : FileBatchStep
}

sealed interface FileBatchEvent {
    /** @property onDone called once the files are saved, or the list of apps is shown. */
    data class Start(val files: List<BatchFile>, val target: FileBatchTarget, val onDone: () -> Unit) : FileBatchEvent
    data object Retry : FileBatchEvent
    data object GoOnWithoutFailed : FileBatchEvent
    data object Cancel : FileBatchEvent
    data object Shared : FileBatchEvent
}

fun aFileBatchState(
    step: FileBatchStep = FileBatchStep.Idle,
    eventSink: (FileBatchEvent) -> Unit = {},
) = FileBatchState(step, eventSink)
