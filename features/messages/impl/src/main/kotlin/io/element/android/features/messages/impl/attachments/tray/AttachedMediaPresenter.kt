/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewEvent
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewState
import io.element.android.features.messages.impl.attachments.preview.OnDoneListener
import io.element.android.features.messages.impl.attachments.preview.SendActionState
import io.element.android.features.messages.impl.attachments.preview.canEditImage
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditor
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditorState
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEdits
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorEvent
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorPresenter
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorState
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.libraries.textcomposer.model.rememberMarkdownTextEditorState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/** Shows something attached in the message box, to look at it, edit it or choose its quality. What's changed is kept at once. */
@AssistedInject
class AttachedMediaPresenter(
    @Assisted private val place: ComposerPlace,
    @Assisted private val id: String,
    @Assisted private val onDoneListener: OnDoneListener,
    private val attachments: ComposerAttachments,
    private val attachmentImageEditor: AttachmentImageEditor,
    private val outgoingFiles: OutgoingFiles,
    private val mediaOptimizationSelectorPresenterFactory: MediaOptimizationSelectorPresenter.Factory,
) : Presenter<AttachmentsPreviewState?> {
    @AssistedFactory
    interface Factory {
        fun create(place: ComposerPlace, id: String, onDoneListener: OnDoneListener): AttachedMediaPresenter
    }

    /** Null when it isn't attached anymore, e.g. when the system closed the app meanwhile. */
    @Composable
    override fun present(): AttachmentsPreviewState? {
        val current by remember {
            attachments.tray(place).map { tray -> tray.items.find { it.id == id } }
        }.collectAsState(remember { attachments.current(place).items.find { it.id == id } })
        val item = current
        if (item == null) {
            LaunchedEffect(Unit) { onDoneListener() }
            return null
        }
        return present(item)
    }

    @Composable
    private fun present(item: AttachedMedia): AttachmentsPreviewState {
        val coroutineScope = rememberCoroutineScope()
        var imageEditorState by remember { mutableStateOf<AttachmentImageEditorState?>(null) }
        var isApplyingImageEdits by remember { mutableStateOf(false) }
        var displayImageEditError by remember { mutableStateOf(false) }
        val canEditImage by produceState(item.original.info.canEditImage()) {
            if (!value) value = attachmentImageEditor.canEdit(item.original)
        }

        fun changeEdits(change: (AttachmentImageEdits) -> AttachmentImageEdits) {
            imageEditorState = imageEditorState?.let { it.copy(edits = change(it.edits)) }
        }

        fun applyEdits(edits: AttachmentImageEdits) {
            if (!edits.hasChanges) {
                attachments.update(place, id) { it.copy(media = it.media.copy(localMedia = it.original), edits = edits, editedFile = null) }
                item.editedFile?.safeDelete()
                imageEditorState = null
                return
            }
            isApplyingImageEdits = true
            coroutineScope.launch {
                attachmentImageEditor.exportEdits(item.original, edits, into = outgoingFiles.newDirectory())
                    .onSuccess { edited ->
                        val isKept = attachments.update(place, id) {
                            it.copy(media = it.media.copy(localMedia = edited.localMedia), edits = edits, editedFile = edited.file)
                        }
                        (if (isKept) item.editedFile else edited.file)?.safeDelete()
                        imageEditorState = null
                    }
                    .onFailure {
                        Timber.e(it, "Failed to edit an image")
                        displayImageEditError = true
                    }
                isApplyingImageEdits = false
            }
        }

        fun handleEvent(event: AttachmentsPreviewEvent) {
            when (event) {
                AttachmentsPreviewEvent.CancelAndDismiss -> onDoneListener()
                AttachmentsPreviewEvent.OpenImageEditor -> imageEditorState = AttachmentImageEditorState(item.original, item.edits, previewDebug = false)
                AttachmentsPreviewEvent.CloseImageEditor -> if (!isApplyingImageEdits) imageEditorState = null
                AttachmentsPreviewEvent.RotateImageToTheLeft -> changeEdits { it.rotateAntiClockwise() }
                AttachmentsPreviewEvent.FlipImageHorizontally -> changeEdits { it.flipHorizontally() }
                AttachmentsPreviewEvent.FlipImageVertically -> changeEdits { it.flipVertically() }
                AttachmentsPreviewEvent.ResetImageEdits -> changeEdits { AttachmentImageEdits() }
                is AttachmentsPreviewEvent.UpdateImageCropRect -> changeEdits { it.copy(cropRect = event.cropRect) }
                AttachmentsPreviewEvent.ApplyImageEdits -> if (!isApplyingImageEdits) imageEditorState?.let { applyEdits(it.edits) }
                AttachmentsPreviewEvent.ClearImageEditError -> displayImageEditError = false
                // It's sent from the message box, and it's the only one here.
                AttachmentsPreviewEvent.SendAttachment,
                AttachmentsPreviewEvent.CancelAndClearSendState,
                is AttachmentsPreviewEvent.SetCurrentCarouselIndex -> Unit
            }
        }

        return AttachmentsPreviewState(
            attachments = persistentListOf(item.media),
            imageEditorState = imageEditorState,
            canEditImage = canEditImage,
            isApplyingImageEdits = isApplyingImageEdits,
            displayImageEditError = displayImageEditError,
            sendActionState = SendActionState.Idle,
            textEditorState = TextEditorState.Markdown(rememberMarkdownTextEditorState(initialText = null, initialFocus = false), isRoomEncrypted = null),
            mediaOptimizationSelectorState = quality(item),
            displayFileTooLargeError = false,
            currentIndex = 0,
            eventSink = ::handleEvent,
        )
    }

    /** The choice of quality, as it was left. */
    @Composable
    private fun quality(item: AttachedMedia): MediaOptimizationSelectorState {
        val state = remember { mediaOptimizationSelectorPresenterFactory.create(0, item.original, item.media.sendAsFile) }.present()
        // The selector starts with what the settings say.
        LaunchedEffect(state.isImageOptimizationEnabled != null) {
            if (state.isImageOptimizationEnabled != null) {
                item.compressImages?.let { state.eventSink(MediaOptimizationSelectorEvent.SelectImageOptimization(it)) }
            }
        }
        LaunchedEffect(state.selectedVideoPreset != null) {
            if (state.selectedVideoPreset != null) {
                item.videoPreset?.let { state.eventSink(MediaOptimizationSelectorEvent.SelectVideoPreset(it)) }
            }
        }
        return state.copy(
            eventSink = { event ->
                when (event) {
                    is MediaOptimizationSelectorEvent.SelectImageOptimization -> attachments.update(place, id) { it.copy(compressImages = event.enabled) }
                    is MediaOptimizationSelectorEvent.SelectVideoPreset -> attachments.update(place, id) { it.copy(videoPreset = event.preset) }
                    MediaOptimizationSelectorEvent.OpenVideoPresetSelectorDialog,
                    MediaOptimizationSelectorEvent.DismissVideoPresetSelectorDialog -> Unit
                }
                state.eventSink(event)
            },
        )
    }
}
