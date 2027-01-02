/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import androidx.compose.material3.SnackbarDuration
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.impl.attachments.preview.isImageAttachment
import io.element.android.features.messages.impl.attachments.video.VideoCompressionPresetSelector
import io.element.android.features.messages.impl.attachments.video.VideoMetadataExtractor
import io.element.android.features.messages.impl.attachments.video.VideoUploadEstimation
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.flatMap
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.api.scheduled.UploadedFile
import io.element.android.libraries.matrix.api.telemat.OutgoingAlbum
import io.element.android.libraries.mediaupload.api.MaxUploadSizeProvider
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.api.MediaSender
import io.element.android.libraries.mediaupload.api.MediaSenderRoomFactory
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.api.allFiles
import io.element.android.libraries.mediaupload.api.compressorHelper
import io.element.android.libraries.mediaupload.api.mimeTypeInAlbum
import io.element.android.libraries.mediaupload.api.toGalleryItemInfo
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

/**
 * What to send from the message box.
 *
 * @property place where it was written.
 * @property caption the text, which goes with the last file, like the reply. Null for none.
 * @property inReplyToSender who wrote the message it answers, to mention them.
 * @property sendAtMillis when the homeserver is to send it, or null for now.
 * @property draft puts the text and the reply back, if they aren't sent.
 */
class AttachmentsMessage(
    val place: ComposerPlace,
    val items: List<AttachedMedia>,
    val caption: String?,
    val formattedCaption: String?,
    val inReplyToEventId: EventId?,
    val draft: ComposerDraft?,
    val inReplyToSender: UserId? = null,
    val sendAtMillis: Long? = null,
)

/** Sends or schedules what was collected in the message box, one message each. What can't be sent goes back there. */
@SingleIn(SessionScope::class)
@Inject
class AttachmentsSender(
    private val attachments: ComposerAttachments,
    private val client: MatrixClient,
    private val mediaSenderRoomFactory: MediaSenderRoomFactory,
    private val mediaOptimizationConfigProvider: MediaOptimizationConfigProvider,
    private val maxUploadSizeProvider: MaxUploadSizeProvider,
    private val videoMetadataExtractorFactory: VideoMetadataExtractor.Factory,
    private val videoCompressionPresetSelector: VideoCompressionPresetSelector,
    private val outgoingFiles: OutgoingFiles,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) {
    private class TooLarge : Exception("The file is too large")

    /** Files sent one after another arrive in that order, however long each takes to prepare. */
    private val turns = ConcurrentHashMap<ComposerPlace, Mutex>()
    private val preparing = ConcurrentHashMap<Job, ComposerPlace>()

    /**
     * @param beforeSending called once the files are ready, before the first is sent.
     * @param onSent called once the last one is sent.
     */
    fun send(
        message: AttachmentsMessage,
        room: JoinedRoom,
        mediaSender: MediaSender,
        beforeSending: suspend () -> Unit = {},
        onSent: () -> Unit = {},
    ) {
        val job = sessionCoroutineScope.launch(start = CoroutineStart.LAZY) {
            val ready = mutableListOf<Pair<AttachedMedia, MediaUploadInfo>>()
            var isStarted = false
            try {
                turns.getOrPut(message.place) { Mutex() }.withLock {
                    val failed = mutableMapOf<AttachedMedia, Throwable>()
                    message.items.forEach { item ->
                        prepare(item, mediaSender)
                            .onSuccess { ready.add(item to it) }
                            .onFailure { cause ->
                                if (cause is CancellationException) throw cause
                                Timber.e(cause, "Failed to prepare a file")
                                failed[item] = cause
                            }
                    }
                    val uploaded = message.sendAtMillis?.let { upload(message, ready.map { it.second }) }
                    if (uploaded == null) beforeSending()
                    isStarted = true
                    withContext(NonCancellable) {
                        attachments.onPrepared(message.place, message.items)
                        val isCaptionSent = if (uploaded != null) {
                            schedule(message, uploaded)
                                .onFailure { cause ->
                                    Timber.e(cause, "Failed to schedule files")
                                    ready.forEach { (item, _) -> failed[item] = cause }
                                }
                                .isSuccess && ready.isNotEmpty()
                        } else {
                            withSender(message, room, mediaSender) { sendAll(message, ready, it, failed) }
                        }
                        val unsent = message.items.filter { it in failed }
                        (message.items - unsent.toSet()).forEach(attachments::deleteFiles)
                        if (isCaptionSent) onSent()
                        if (unsent.isNotEmpty()) {
                            attachments.giveBack(message.place, unsent, message.draft.takeUnless { isCaptionSent })
                            snackbarDispatcher.post(SnackbarMessage(messageResId = 0, duration = SnackbarDuration.Long, text = unsentText(failed.values, message.sendAtMillis != null)))
                        }
                    }
                }
            } finally {
                if (!isStarted) attachments.giveBack(message.place, message.items, message.draft)
                ready.forEach { (_, info) -> info.allFiles().forEach(::deletePrepared) }
            }
        }
        preparing[job] = message.place
        job.invokeOnCompletion { preparing.remove(job) }
        job.start()
    }

    /** Stops preparing the files of [place], which puts them back in the message box. Those being sent already aren't stopped. */
    fun cancel(place: ComposerPlace) {
        preparing.filterValues { it == place }.keys.forEach { it.cancel() }
    }

    private suspend fun upload(message: AttachmentsMessage, files: List<MediaUploadInfo>): Result<List<UploadedFile>> {
        if (files.isEmpty()) return Result.success(emptyList())
        return client.scheduledMessagesService.uploadFiles(
            roomId = message.place.roomId,
            files = files.map { it.toGalleryItemInfo() },
            caption = message.caption,
            formattedCaption = message.formattedCaption,
        )
    }

    private suspend fun schedule(message: AttachmentsMessage, uploaded: Result<List<UploadedFile>>): Result<Unit> = uploaded.flatMap { files ->
        if (files.isEmpty()) return@flatMap Result.success(Unit)
        client.scheduledMessagesService.scheduleFiles(
            roomId = message.place.roomId,
            files = files,
            sendAtMillis = message.sendAtMillis ?: System.currentTimeMillis(),
            relation = ScheduledRelation(message.place.threadRoot, message.inReplyToEventId, message.inReplyToSender),
        )
    }

    /** Returns whether the last one was sent, with the text. */
    private suspend fun sendAll(
        message: AttachmentsMessage,
        ready: List<Pair<AttachedMedia, MediaUploadInfo>>,
        sender: MediaSender,
        failed: MutableMap<AttachedMedia, Throwable>,
    ): Boolean {
        var isLastSent = false
        val album = OutgoingAlbum.of(ready.map { (_, info) -> info.mimeTypeInAlbum() })
        ready.forEachIndexed { index, (item, info) ->
            val isLast = index == ready.lastIndex
            sender.sendPreProcessedMedia(
                mediaUploadInfo = info,
                caption = message.caption.takeIf { isLast },
                formattedCaption = message.formattedCaption.takeIf { isLast },
                inReplyToEventId = message.inReplyToEventId.takeIf { isLast },
                album = album.takeIf { info.mimeTypeInAlbum() != null },
            )
                .onSuccess { isLastSent = isLast }
                .onFailure { cause ->
                    Timber.e(cause, "Failed to send a file")
                    failed[item] = cause
                }
        }
        return isLastSent
    }

    /** The chat may have been left while its files were prepared: they are sent all the same. */
    private suspend fun withSender(
        message: AttachmentsMessage,
        room: JoinedRoom,
        mediaSender: MediaSender,
        block: suspend (MediaSender) -> Boolean,
    ): Boolean {
        if (room.roomCoroutineScope.isActive || message.place.threadRoot != null) return block(mediaSender)
        val reopened = client.getJoinedRoom(message.place.roomId) ?: return block(mediaSender)
        return reopened.use { block(mediaSenderRoomFactory.create(client, it)) }
    }

    private suspend fun prepare(item: AttachedMedia, mediaSender: MediaSender): Result<MediaUploadInfo> = withContext(dispatchers.io) {
        runCatchingExceptions {
            val localMedia = item.media.localMedia
            val maxSize = maxUploadSizeProvider.getMaxUploadSize().getOrNull() ?: Long.MAX_VALUE
            val isCompressed = localMedia.info.isImageAttachment() || localMedia.info.mimeType.isMimeTypeVideo()
            if (!isCompressed && (localMedia.info.fileSize ?: 0L) > maxSize) throw TooLarge()
            val directory = outgoingFiles.newDirectory()
            val processed = mediaSender.preProcessMedia(localMedia.uri, localMedia.info.mimeType, directory, configOf(item, maxSize))
                .onFailure { directory.delete() }
                .getOrThrow()
            val prepared = processed.moved()
            if (prepared.file != processed.file) directory.delete()
            if (prepared.file.length() > maxSize) {
                prepared.allFiles().forEach(::deletePrepared)
                throw TooLarge()
            }
            prepared
        }
    }

    private suspend fun configOf(item: AttachedMedia, maxSize: Long): MediaOptimizationConfig {
        val settings = mediaOptimizationConfigProvider.get()
        val preset = if (item.media.sendAsFile) VideoCompressionPreset.HIGH else item.videoPreset ?: settings.videoCompressionPreset
        val fittingPreset = if (item.media.localMedia.info.mimeType.isMimeTypeVideo()) {
            val estimations = estimations(item, maxSize)
            val best = videoCompressionPresetSelector.selectBestVideoPreset(preset, estimations)
            if (estimations is AsyncData.Success && best is AsyncData.Failure) throw TooLarge()
            best.dataOrNull() ?: preset
        } else {
            preset
        }
        return MediaOptimizationConfig(
            compressImages = !item.media.sendAsFile && (item.compressImages ?: settings.compressImages),
            videoCompressionPreset = fittingPreset,
        )
    }

    private fun estimations(item: AttachedMedia, maxSize: Long): AsyncData<ImmutableList<VideoUploadEstimation>> {
        return videoMetadataExtractorFactory.create(item.media.localMedia.uri).use { extractor ->
            val size = extractor.getSize().getOrElse { return@use AsyncData.Loading() }
            val duration = extractor.getDuration().getOrElse { return@use AsyncData.Loading() }
            AsyncData.Success(
                VideoCompressionPreset.entries.map { preset ->
                    val bytesPerSecond = preset.compressorHelper().calculateOptimalBitrate(size, 30) / 8f
                    // 10% more, to be safe.
                    val bytes = (bytesPerSecond * duration.inWholeSeconds * 1.1f).roundToLong()
                    VideoUploadEstimation(preset, bytes, canUpload = bytes <= maxSize)
                }.toImmutableList()
            )
        }
    }

    /** Prepared files are named like the original ones, in the same directory: another one of that name would replace this one. */
    private fun MediaUploadInfo.moved(): MediaUploadInfo {
        val directory = attachments.newDirectory()
        fun File.moved(prefix: String = "") = File(directory, prefix + name).let { target -> if (renameTo(target)) target else this }
        return when (this) {
            is MediaUploadInfo.Image -> copy(file = file.moved(), thumbnailFile = thumbnailFile?.moved("thumbnail-"))
            is MediaUploadInfo.Video -> copy(file = file.moved(), thumbnailFile = thumbnailFile?.moved("thumbnail-"))
            is MediaUploadInfo.Audio -> copy(file = file.moved())
            is MediaUploadInfo.VoiceMessage -> copy(file = file.moved())
            is MediaUploadInfo.AnyFile -> copy(file = file.moved())
        }
    }

    private fun deletePrepared(file: File) {
        file.delete()
        // Its own directory, once it's empty.
        file.parentFile?.takeIf { it.list()?.isEmpty() == true }?.delete()
    }

    private fun unsentText(causes: Collection<Throwable>, isScheduled: Boolean): String {
        val sent = if (isScheduled) "scheduled" else "sent"
        val title = if (causes.size == 1) "A file wasn't $sent." else "${causes.size} files weren't $sent."
        val reasons = causes.map {
            when {
                it is TooLarge -> "It's too large."
                isScheduled && it.isUnverifiedDevice() -> "You or someone here has an unverified device."
                else -> "Something went wrong."
            }
        }.distinct()
        val reason = if (causes.size > 1) reasons.joinToString(" ") { it.replace("It's too large.", "Too large.") } else reasons.first()
        return "$title $reason You'll find what wasn't $sent in the message box."
    }
}

/** An encrypted message can't be scheduled then. The SDK tells it only in the text of the error. */
internal fun Throwable.isUnverifiedDevice() = message.orEmpty().contains("unsigned devices")
