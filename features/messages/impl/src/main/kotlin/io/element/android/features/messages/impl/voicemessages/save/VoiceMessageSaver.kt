/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.save

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContentWithAttachment
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent
import io.element.android.libraries.androidutils.file.saveWithUniqueFileName
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.media.MatrixMediaLoader
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val VOICE_MESSAGE = "Voice message"
private const val VIDEO_MESSAGE = "Video message"

/** The extension of the message's own file: "ogg", or what the messenger it came from uses. */
internal fun TimelineItemVoiceContent.originalExtension(): String {
    val type = mimeType.substringBefore(';')
    return when {
        "ogg" in type || "opus" in type -> "ogg"
        "mpeg" in type || "mp3" in type -> "mp3"
        "mp4" in type || "m4a" in type || "aac" in type -> "m4a"
        else -> fileExtension.lowercase().takeIf { it.matches(Regex("[a-z0-9]{2,4}")) } ?: "ogg"
    }
}

/** The extension of a video message's file: "mp4" nearly always. */
internal fun TimelineItemVideoContent.originalExtension(): String = when (mimeType.substringBefore(';')) {
    "video/webm" -> "webm"
    "video/quicktime" -> "mov"
    else -> "mp4"
}

/** "Voice message Anna 2026-12-28 14-30-05.mp3": most of these messages have no name of their own, or all the same. */
internal fun messageFileName(kind: String, sender: String?, sentTimeMillis: Long, extension: String): String {
    val time = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(Date(sentTimeMillis))
    val name = sender.orEmpty()
        .replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
    return listOf(kind, name, time).filter { it.isNotEmpty() }.joinToString(" ") + ".$extension"
}

/** Saves voice and round video messages to the device's downloads: as they were sent, or voice messages as MP3. */
@Inject
class VoiceMessageSaver(
    @ApplicationContext private val context: Context,
    private val mediaLoader: MatrixMediaLoader,
    private val dispatchers: CoroutineDispatchers,
) {
    suspend fun saveVoice(event: TimelineItem.Event, content: TimelineItemVoiceContent, asMp3: Boolean): Result<Unit> {
        val extension = content.originalExtension()
        if (!asMp3 || extension == "mp3") return saveOriginal(event, content, VOICE_MESSAGE, extension)
        return withDownloaded(content) { source ->
            // Converted before anything is saved, so a failure leaves no broken file in the downloads.
            val converted = File.createTempFile("voice", ".mp3", context.cacheDir)
            try {
                converted.outputStream().buffered().use { convertToMp3(source, it) }
                saveToDownloads(converted, event.fileName(VOICE_MESSAGE, "mp3"), "audio/mpeg")
            } finally {
                converted.delete()
            }
        }
    }

    suspend fun saveVideo(event: TimelineItem.Event, content: TimelineItemVideoContent): Result<Unit> =
        saveOriginal(event, content, VIDEO_MESSAGE, content.originalExtension())

    private suspend fun saveOriginal(event: TimelineItem.Event, content: TimelineItemEventContentWithAttachment, kind: String, extension: String) =
        withDownloaded(content) { source ->
            saveToDownloads(source, event.fileName(kind, extension), content.mimeType.substringBefore(';'))
        }

    private suspend fun withDownloaded(content: TimelineItemEventContentWithAttachment, save: suspend (File) -> Unit): Result<Unit> =
        withContext(dispatchers.io) {
            runCatchingExceptions {
                mediaLoader.downloadMediaFile(content.mediaSource, content.mimeType, content.filename).getOrThrow().use { save(File(it.path())) }
            }.onFailure { Timber.e(it, "Failed to save a voice or video message") }
        }

    private fun TimelineItem.Event.fileName(kind: String, extension: String) =
        messageFileName(kind, senderProfile.getDisplayName(), sentTimeMillis, extension)

    private fun saveToDownloads(file: File, name: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(file, name, mimeType)
        } else {
            val target = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)
            target.outputStream().use { file.copyTo(it) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveWithMediaStore(file: File, name: String, mimeType: String) {
        val resolver = context.contentResolver
        val uri = saveWithUniqueFileName(name) { displayName ->
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        } ?: throw IOException("Unable to create the file in the downloads")
        checkNotNull(resolver.openOutputStream(uri)).use { file.copyTo(it) }
    }

    private fun File.copyTo(output: OutputStream) {
        inputStream().use { it.copyTo(output) }
    }
}
