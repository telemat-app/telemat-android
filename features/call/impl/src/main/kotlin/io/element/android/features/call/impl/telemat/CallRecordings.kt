/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import android.content.Context
import androidx.core.net.toUri
import io.element.android.libraries.androidutils.file.saveToDownloads
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaSenderRoomFactory
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale

/** How calls are recorded: `call_recording` in the account's settings. */
data class RecordingOptions(val withPicture: Boolean = true, val toChat: Boolean = true)

/** "2026-12-31 14-05", which all systems take in a file's name. */
internal fun fileTime(time: Long): String = SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ROOT).format(Date(time))

/** A recording being made: Element Call's page hands it over piece by piece, a long one as several files. */
internal class CallRecording(private val folder: File, private val mime: String, private val options: RecordingOptions, private val startedAt: Long) {
    private val durations = mutableMapOf<Int, Long>()
    private val parts = sortedSetOf<Int>()
    private val taken = mutableSetOf<Int>()

    fun add(part: Int, data: ByteArray) {
        if (part in taken) return
        parts += part
        val file = fileOf(part)
        writing += file.path
        folder.mkdirs()
        file.appendBytes(data)
    }

    fun setDuration(part: Int, duration: Long) {
        durations[part] = duration
    }

    /** The finished file of a part; null when it's empty or was taken already. */
    fun take(part: Int): RecordedFile? {
        val file = fileOf(part)
        if (!file.exists() || !taken.add(part)) return null
        val duration = durations[part] ?: (System.currentTimeMillis() - startedAt).takeIf { part == 0 }
        if (duration != null) runCatchingExceptions { writeWebmDuration(file, duration) }.onFailure { Timber.w(it, "No duration in the recording") }
        return RecordedFile(file, mime.substringBefore(';'), options.toChat)
    }

    fun takeAll(): List<RecordedFile> = parts.toList().mapNotNull(::take)

    fun delete() {
        folder.deleteRecursively()
    }

    private fun fileOf(part: Int): File {
        val extension = if ("mp4" in mime) (if (options.withPicture) "mp4" else "m4a") else "webm"
        val suffix = if (part > 0) " (${part + 1})" else ""
        return File(folder, "Call recording ${fileTime(startedAt)}$suffix.$extension")
    }

    companion object {
        /** The files of this run of the app; others were left by one that ended before they were sent or saved. */
        val writing: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    }
}

internal class RecordedFile(val file: File, val mime: String, val toChat: Boolean)

/** Sends the recordings and screenshots of a call to its chat, or saves them on the device. */
internal class CallFiles(
    private val context: Context,
    private val client: MatrixClient,
    private val mediaSenderFactory: MediaSenderRoomFactory,
    private val room: JoinedRoom,
    private val tell: (String) -> Unit,
) {
    // Not in the cache: until they're delivered, they're the only copy.
    private val folder = File(context.filesDir, "call-recordings")

    fun newRecording(mime: String, options: RecordingOptions): CallRecording {
        val now = System.currentTimeMillis()
        return CallRecording(File(folder, now.toString()), mime, options, now)
    }

    /** Sends a file of the recording to the chat, or saves it; a file the chat can't have is saved too, never lost. */
    suspend fun deliver(recorded: RecordedFile) {
        if (!recorded.toChat) {
            save(recorded, "Call recording saved in your downloads")
            return
        }
        val limit = client.getMaxFileUploadSize().getOrNull()
        if (limit != null && recorded.file.length() > limit) {
            save(recorded, "The recording is too big for the chat, so it's in your downloads")
            return
        }
        send(recorded.file, recorded.mime)
            .onSuccess { recorded.file.deleteWithFolder() }
            .onFailure { save(recorded, "Couldn't send the recording, so it's in your downloads") }
    }

    suspend fun deliverScreenshot(jpeg: ByteArray, toChat: Boolean) = withContext(Dispatchers.IO) {
        val shot = File(context.cacheDir, "call-screenshots/Call ${fileTime(System.currentTimeMillis())}.jpg")
        runCatchingExceptions {
            shot.parentFile?.mkdirs()
            shot.writeBytes(jpeg)
            if (toChat) send(shot, "image/jpeg").getOrThrow() else context.saveToDownloads(shot, shot.name, "image/jpeg")
        }.onFailure {
            Timber.w(it, "Couldn't deliver a screenshot of the call")
            tell(if (toChat) "Couldn't send the screenshot" else "Couldn't save the screenshot")
        }
        shot.delete()
    }

    /** Recordings the app was closed on, before they were delivered. */
    suspend fun rescue() {
        val left = withContext(Dispatchers.IO) {
            folder.listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }.filter { it.path !in CallRecording.writing }
        }
        left.forEach { file ->
            CallRecording.writing += file.path
            val mime = when (file.extension) {
                "mp4" -> "video/mp4"
                "m4a" -> "audio/mp4"
                else -> "video/webm"
            }
            save(RecordedFile(file, mime, toChat = false), "The recording of an earlier call is in your downloads")
        }
    }

    private suspend fun save(recorded: RecordedFile, done: String) {
        withContext(Dispatchers.IO) {
            runCatchingExceptions { context.saveToDownloads(recorded.file, recorded.file.name, recorded.mime) }
        }.onSuccess {
            recorded.file.deleteWithFolder()
            tell(done)
        }.onFailure {
            Timber.e(it, "Couldn't save the call's recording")
            tell("Couldn't save the recording")
        }
    }

    private suspend fun send(file: File, mime: String): Result<Unit> = mediaSenderFactory.create(client, room).sendMedia(
        uri = file.toUri(),
        mimeType = mime,
        mediaOptimizationConfig = MediaOptimizationConfig(
            compressImages = false,
            videoCompressionPreset = VideoCompressionPreset.STANDARD,
            isVideoAlreadyCompressed = true,
        ),
    ).onFailure { Timber.w(it, "Couldn't send a file of the call") }

    private fun File.deleteWithFolder() {
        delete()
        // Only when it's empty.
        parentFile?.delete()
    }
}

/** Reads what Element Call's page says about how to record. */
internal fun JSONObject.toRecordingOptions() = RecordingOptions(withPicture = optBoolean("picture", true), toChat = optString("to") != "device")
