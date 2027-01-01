/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.batch

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.ProgressCallback
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.media.toFile
import io.element.android.libraries.mediaviewer.api.R
import io.element.android.libraries.mediaviewer.api.batch.BatchFile
import io.element.android.libraries.mediaviewer.api.batch.FileBatchEvent
import io.element.android.libraries.mediaviewer.api.batch.FileBatchState
import io.element.android.libraries.mediaviewer.api.batch.FileBatchStep
import io.element.android.libraries.mediaviewer.api.batch.FileBatchTarget
import io.element.android.libraries.mediaviewer.api.local.LocalMediaFactory
import io.element.android.libraries.mediaviewer.impl.local.LocalMediaActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.days

/**
 * Not in "temp/media", which is emptied whenever the app's process starts: the app the files were shared with can still
 * be uploading them then.
 */
private const val SHARED_FILES = "shared_files"

/** How long the app the files were shared with has to read them. */
private val KEPT_FOR = 1.days

@Inject
class FileBatchPresenter(
    @ApplicationContext private val context: Context,
    private val mediaLoader: MatrixMediaLoader,
    private val localMediaFactory: LocalMediaFactory,
    private val localMediaActions: LocalMediaActions,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val buildMeta: BuildMeta,
    private val dispatchers: CoroutineDispatchers,
) : Presenter<FileBatchState> {
    /** What was asked for, with the files downloaded so far, so that trying again only downloads the others. */
    private class Batch(val request: FileBatchEvent.Start, val folder: File) {
        val names = uniqueNames(request.files.map { it.name })
        val downloaded = sortedMapOf<Int, File>()
    }

    @Composable
    override fun present(): FileBatchState {
        val coroutineScope = rememberCoroutineScope()
        var step by remember { mutableStateOf<FileBatchStep>(FileBatchStep.Idle) }
        var running by remember { mutableStateOf<Batch?>(null) }
        var job by remember { mutableStateOf<Job?>(null) }

        fun finish() {
            step = FileBatchStep.Idle
            running?.request?.onDone?.invoke()
            running = null
        }

        suspend fun handOver(batch: Batch) {
            when (batch.request.target) {
                FileBatchTarget.Share -> step = FileBatchStep.ReadyToShare(batch.shareIntent())
                FileBatchTarget.Save -> {
                    val isSaved = batch.save()
                    snackbarDispatcher.post(SnackbarMessage(text = savedMessage(batch.downloaded.size.takeIf { isSaved })))
                    withContext(dispatchers.io) { batch.folder.deleteRecursively() }
                    if (isSaved) finish() else step = FileBatchStep.Idle
                }
            }
        }

        suspend fun download(batch: Batch) {
            // The last of the progress can arrive once it has been cancelled.
            batch.download { if (running === batch) step = it }
            val total = batch.request.files.size
            val failed = total - batch.downloaded.size
            if (failed > 0) step = FileBatchStep.SomeFailed(failed, total) else handOver(batch)
        }

        fun handleEvent(event: FileBatchEvent) {
            when (event) {
                is FileBatchEvent.Start -> {
                    if (event.files.isEmpty() || job?.isActive == true) return
                    val newBatch = Batch(event, File(context.cacheDir, "$SHARED_FILES/${System.currentTimeMillis()}"))
                    running = newBatch
                    step = FileBatchStep.Downloading(current = 1, total = event.files.size, progress = 0f)
                    job = coroutineScope.launch { download(newBatch) }
                }
                FileBatchEvent.Retry -> running?.let { job = coroutineScope.launch { download(it) } }
                FileBatchEvent.GoOnWithoutFailed -> running?.let { job = coroutineScope.launch { handOver(it) } }
                FileBatchEvent.Cancel -> {
                    val folder = running?.folder
                    val cancelled = job
                    cancelled?.cancel()
                    step = FileBatchStep.Idle
                    running = null
                    job = null
                    coroutineScope.launch(dispatchers.io) {
                        cancelled?.join()
                        folder?.deleteRecursively()
                    }
                }
                FileBatchEvent.Shared -> finish()
            }
        }

        return FileBatchState(step = step, eventSink = ::handleEvent)
    }

    private suspend fun Batch.download(onStep: (FileBatchStep) -> Unit) = withContext(dispatchers.io) {
        deleteOldBatches()
        folder.mkdirs()
        val total = request.files.size
        request.files.forEachIndexed { index, file ->
            if (index in downloaded) return@forEachIndexed
            ensureActive()
            fun progress(fraction: Float) = onStep(
                FileBatchStep.Downloading(current = index + 1, total = total, progress = (index + fraction.coerceIn(0f, 1f)) / total)
            )
            progress(0f)
            val target = File(folder, names[index])
            val callback = object : ProgressCallback {
                override fun onProgress(current: Long, total: Long) {
                    if (total > 0) progress(current.toFloat() / total)
                }
            }
            mediaLoader.downloadMediaFile(file.source, file.mimeType, file.name, progressCallback = callback)
                .mapCatching { mediaFile ->
                    mediaFile.use { if (!it.persist(target.path)) it.toFile().copyTo(target, overwrite = true) }
                }
                .onSuccess { downloaded[index] = target }
                .onFailure { Timber.e(it, "Failed to download a file to share") }
        }
    }

    private suspend fun Batch.save(): Boolean = downloaded.all { (index, file) ->
        val localMedia = localMediaFactory.createFromUri(file.toUri(), request.files[index].mimeType, names[index], null)
        localMediaActions.saveOnDisk(localMedia).isSuccess
    }

    private fun Batch.shareIntent(): Intent {
        val uris = ArrayList<Uri>(downloaded.values.map { FileProvider.getUriForFile(context, "${buildMeta.applicationId}.fileprovider", it) })
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        send.setType(commonMimeType(downloaded.keys.map { request.files[it].mimeType }))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    private fun savedMessage(count: Int?): String = if (count == null) {
        context.getString(R.string.file_batch_save_failed)
    } else {
        context.resources.getQuantityString(R.plurals.file_batch_saved, count, count)
    }

    private fun deleteOldBatches() {
        val oldest = System.currentTimeMillis() - KEPT_FOR.inWholeMilliseconds
        runCatchingExceptions {
            File(context.cacheDir, SHARED_FILES).listFiles()
                ?.filter { (it.name.toLongOrNull() ?: 0) < oldest }
                ?.forEach { it.deleteRecursively() }
        }
    }
}

/** What all the files are, one type, one kind of types or anything: apps are offered by it. */
internal fun commonMimeType(mimeTypes: List<String>): String {
    val types = mimeTypes.map { it.substringBefore(';').trim().lowercase() }.distinct()
    types.singleOrNull()?.takeIf { '/' in it }?.let { return it }
    val kind = types.map { it.substringBefore('/') }.distinct().singleOrNull()
    return if (kind.isNullOrEmpty()) MimeTypes.Any else "$kind/*"
}

/** The files' names, as names of files in one folder: photos are often all called the same. */
internal fun uniqueNames(names: List<String>): List<String> {
    val used = mutableSetOf<String>()
    return names.map { original ->
        val name = original.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().trimStart('.').takeLast(MAX_NAME_LENGTH).ifEmpty { "file" }
        val extension = name.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
        generateSequence(0) { it + 1 }
            .map { if (it == 0) name else "${name.removeSuffix(extension)} ($it)$extension" }
            .first { used.add(it.lowercase()) }
    }
}

private const val MAX_NAME_LENGTH = 120
