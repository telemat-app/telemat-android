/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewEvent
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditor
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEdits
import io.element.android.features.messages.impl.attachments.preview.imageeditor.EditedLocalMedia
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorEvent
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorState
import io.element.android.features.messages.impl.fixtures.someComposerAttachments
import io.element.android.features.messages.test.attachments.video.FakeMediaOptimizationSelectorPresenterFactory
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.test.viewer.aLocalMedia
import io.element.android.tests.testutils.test
import io.mockk.mockk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File

class AttachedMediaPresenterTest {
    private val place = ComposerPlace(A_ROOM_ID, null)
    private val original = aLocalMedia(mockk("original"))
    private val edited = aLocalMedia(mockk("edited"))
    private val item = AttachedMedia(Attachment.Media(original), id = "a")

    @Test
    fun `an edited image takes the place of the attached one, and editing can be undone`() = runTest {
        val attachments = someComposerAttachments().apply { add(place, listOf(item)) }
        createPresenter(attachments).test {
            var state = awaitItem()!!
            state.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            awaitItem()!!.eventSink(AttachmentsPreviewEvent.RotateImageToTheLeft)
            awaitItem()!!.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            advanceUntilIdle()
            state = expectMostRecentItem()!!
            assertThat(state.imageEditorState).isNull()
            assertThat(attachments.current(place).items.single().media.localMedia).isEqualTo(edited)

            state.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editor = awaitItem()!!
            assertThat(editor.imageEditorState?.localMedia).isEqualTo(original)
            assertThat(editor.imageEditorState?.edits?.hasChanges).isTrue()
            editor.eventSink(AttachmentsPreviewEvent.ResetImageEdits)
            awaitItem()!!.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            advanceUntilIdle()
            assertThat(attachments.current(place).items).containsExactly(item)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the chosen quality is kept`() = runTest {
        val attachments = someComposerAttachments().apply { add(place, listOf(item)) }
        createPresenter(attachments).test {
            awaitItem()!!.mediaOptimizationSelectorState.eventSink(MediaOptimizationSelectorEvent.SelectImageOptimization(false))
            assertThat(attachments.current(place).items.single().compressImages).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `it closes when it isn't attached anymore`() = runTest {
        var isDone = false
        createPresenter(someComposerAttachments()) { isDone = true }.test {
            assertThat(awaitItem()).isNull()
            advanceUntilIdle()
            assertThat(isDone).isTrue()
        }
    }

    private fun createPresenter(attachments: ComposerAttachments, onDone: () -> Unit = {}) = AttachedMediaPresenter(
        place = place,
        id = item.id,
        onDoneListener = { onDone() },
        attachments = attachments,
        outgoingFiles = OutgoingFiles(File(System.getProperty("java.io.tmpdir"))),
        attachmentImageEditor = object : AttachmentImageEditor {
            override suspend fun canEdit(localMedia: LocalMedia) = true
            override suspend fun exportEdits(localMedia: LocalMedia, edits: AttachmentImageEdits, into: TempDirectory) =
                Result.success(EditedLocalMedia(edited, File("edited.jpeg")))
        },
        mediaOptimizationSelectorPresenterFactory = FakeMediaOptimizationSelectorPresenterFactory {
            MediaOptimizationSelectorState(
                index = 0,
                maxUploadSize = AsyncData.Uninitialized,
                videoSizeEstimations = AsyncData.Uninitialized,
                isImageOptimizationEnabled = true,
                selectedVideoPreset = null,
                displayMediaSelectorViews = true,
                displayVideoPresetSelectorDialog = false,
                eventSink = {},
            )
        },
    )
}
