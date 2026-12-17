/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.roundvideo

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Telegram's video messages are squares of at most 640px; 384px keeps them small, like Telegram's own. */
private const val ROUND_VIDEO_SIZE = 384

/**
 * Crops a recorded video to the centred square that a video message ("circle") shows.
 */
@Inject
class RoundVideoProcessor(
    @ApplicationContext private val context: Context,
) {
    suspend fun cropToSquare(input: File): File = withContext(Dispatchers.Main) {
        val output = File(context.cacheDir, input.nameWithoutExtension + "_round.mp4")
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .build()
        val item = EditedMediaItem.Builder(MediaItem.fromUri(input.toURI().toString()))
            .setEffects(
                Effects(
                    emptyList(),
                    listOf(Presentation.createForWidthAndHeight(ROUND_VIDEO_SIZE, ROUND_VIDEO_SIZE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)),
                )
            )
            .build()
        suspendCancellableCoroutine { continuation ->
            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    continuation.resume(output)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    continuation.resumeWithException(exportException)
                }
            })
            transformer.start(item, output.path)
            continuation.invokeOnCancellation { transformer.cancel() }
        }
    }

    /** The recording's first frame, shown in the circle that says it's being sent. */
    suspend fun firstFrame(input: File): ImageBitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(input.path)
            retriever.getFrameAtTime(0)?.asImageBitmap()
        }
            .onFailure { Timber.w(it, "No first frame for a video message") }
            .getOrNull()
            .also { retriever.release() }
    }
}
