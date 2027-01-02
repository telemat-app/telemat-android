/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.fixtures.anAttachmentsSender
import io.element.android.features.messages.impl.fixtures.someComposerAttachments
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.FileInfo
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.api.telemat.OutgoingAlbum
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.scheduled.FakeScheduledMessagesService
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaSender
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.test.FakeMediaSender
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.aPdfMediaInfo
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class AttachmentsSenderTest {
    private val place = ComposerPlace(A_ROOM_ID, null)
    private val draft = ComposerDraft(plainText = "Hi", htmlText = null, draftType = ComposerDraftType.Reply(AN_EVENT_ID))

    @Test
    fun `files are sent in order, once all are ready, with the text and the reply on the last`() = runTest {
        val sender = RecordingSender()
        val attachments = someComposerAttachments()
        send(attachments, sender, listOf(image("a"), image("b"), image("c")))
        advanceUntilIdle()
        assertThat(sender.calls).containsExactly(
            "prepare a", "prepare b", "prepare c", "ready", "send a null null", "send b null null", "send c Hi $AN_EVENT_ID", "sent",
        ).inOrder()
        assertThat(attachments.current(place)).isEqualTo(ComposerTray())
    }

    @Test
    fun `what isn't sent goes back, and the text with it only if it wasn't sent either`() = runTest {
        val attachments = someComposerAttachments()
        val sender = RecordingSender(unsendable = setOf("a"))
        send(attachments, sender, listOf(image("a"), image("b")))
        advanceUntilIdle()
        assertThat(attachments.current(place).items.map { it.id }).containsExactly("a")
        assertThat(attachments.current(place).returnedTexts).isEmpty()

        val others = someComposerAttachments()
        send(others, RecordingSender(unsendable = setOf("b")), listOf(image("a"), image("b")))
        advanceUntilIdle()
        assertThat(others.current(place).items.map { it.id }).containsExactly("b")
        assertThat(others.current(place).returnedTexts).containsExactly(draft)
    }

    @Test
    fun `a file that's too large isn't prepared, and the text goes with the others`() = runTest {
        val attachments = someComposerAttachments()
        val sender = RecordingSender()
        send(attachments, sender, listOf(image("a"), item("b", aPdfMediaInfo().copy(fileSize = 2_000))), maxUploadSize = 1_000)
        advanceUntilIdle()
        assertThat(sender.calls).containsExactly("prepare a", "ready", "send a Hi $AN_EVENT_ID", "sent").inOrder()
        assertThat(attachments.current(place).items.map { it.id }).containsExactly("b")
    }

    @Test
    fun `stopping while they are prepared puts everything back`() = runTest {
        val attachments = someComposerAttachments()
        val sender = RecordingSender(preparing = CompletableDeferred())
        val attachmentsSender = send(attachments, sender, listOf(image("a"), image("b")))
        advanceUntilIdle()
        assertThat(attachments.current(place).preparing).hasSize(2)
        attachments.add(place, listOf(image("c")))
        attachmentsSender.cancel(place)
        advanceUntilIdle()
        val tray = attachments.tray(place).first()
        assertThat(tray.items.map { it.id }).containsExactly("a", "b", "c").inOrder()
        assertThat(tray.preparing).isEmpty()
        assertThat(tray.returnedTexts).containsExactly(draft)
        assertThat(sender.calls).containsExactly("prepare a")
    }

    @Test
    fun `a second message waits for the files of the first`() = runTest {
        val attachments = someComposerAttachments()
        val first = RecordingSender(preparing = CompletableDeferred())
        val attachmentsSender = send(attachments, first, listOf(image("a")))
        attachments.add(place, listOf(image("b")))
        attachmentsSender.send(message(attachments.take(place)), FakeJoinedRoom(), first)
        advanceUntilIdle()
        assertThat(first.calls).containsExactly("prepare a")
        first.preparing?.complete(Unit)
        advanceUntilIdle()
        assertThat(first.calls).containsExactly(
            "prepare a", "ready", "send a Hi $AN_EVENT_ID", "sent", "prepare b", "send b Hi $AN_EVENT_ID",
        ).inOrder()
    }

    @Test
    fun `scheduled files are uploaded and scheduled together, with the text and the reply`() = runTest {
        val service = FakeScheduledMessagesService()
        val attachments = someComposerAttachments()
        val sender = RecordingSender()
        schedule(attachments, service, sender, listOf(image("a"), image("b")))
        advanceUntilIdle()
        assertThat(sender.calls).containsExactly("prepare a", "prepare b", "sent").inOrder()
        val scheduled = service.messages.value.single()
        assertThat(scheduled.files.map { it.name }).containsExactly("a", "b").inOrder()
        assertThat(scheduled.body).isEqualTo("Hi")
        assertThat(scheduled.sendAtMillis).isEqualTo(5_000)
        assertThat(service.relations).containsExactly(ScheduledRelation(inReplyTo = AN_EVENT_ID, inReplyToSender = A_USER_ID))
        assertThat(attachments.current(place)).isEqualTo(ComposerTray())
    }

    @Test
    fun `files that can't be scheduled all go back with the text`() = runTest {
        val service = FakeScheduledMessagesService().apply { scheduleFilesResult = Result.failure(Exception("No")) }
        val attachments = someComposerAttachments()
        schedule(attachments, service, RecordingSender(), listOf(image("a"), image("b")))
        advanceUntilIdle()
        val tray = attachments.current(place)
        assertThat(tray.items.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(tray.preparing).isEmpty()
        assertThat(tray.returnedTexts).containsExactly(draft)
    }

    @Test
    fun `scheduling can be stopped while the files are uploaded`() = runTest {
        val service = FakeScheduledMessagesService().apply { uploadFilesResult = { awaitCancellation() } }
        val attachments = someComposerAttachments()
        val attachmentsSender = schedule(attachments, service, RecordingSender(), listOf(image("a")))
        advanceUntilIdle()
        assertThat(attachments.current(place).preparing).hasSize(1)
        attachmentsSender.cancel(place)
        advanceUntilIdle()
        assertThat(attachments.current(place)).isEqualTo(ComposerTray(items = attachments.current(place).items, returnedTexts = listOf(draft)))
        assertThat(attachments.current(place).items).hasSize(1)
        assertThat(service.messages.value).isEmpty()
    }

    private fun TestScope.schedule(
        attachments: ComposerAttachments,
        service: FakeScheduledMessagesService,
        sender: RecordingSender,
        items: List<AttachedMedia>,
    ): AttachmentsSender {
        attachments.add(place, items)
        return anAttachmentsSender(attachments, client = FakeMatrixClient(scheduledMessagesService = service)).also {
            it.send(
                message = AttachmentsMessage(place, attachments.take(place), "Hi", null, AN_EVENT_ID, draft, A_USER_ID, sendAtMillis = 5_000),
                room = FakeJoinedRoom(),
                mediaSender = sender,
                beforeSending = { sender.calls += "ready" },
                onSent = { sender.calls += "sent" },
            )
        }
    }

    private fun TestScope.send(
        attachments: ComposerAttachments,
        sender: RecordingSender,
        items: List<AttachedMedia>,
        maxUploadSize: Long = Long.MAX_VALUE,
    ): AttachmentsSender {
        attachments.add(place, items)
        return anAttachmentsSender(attachments, maxUploadSize = maxUploadSize).also {
            it.send(
                message = message(attachments.take(place)),
                room = FakeJoinedRoom(),
                mediaSender = sender,
                beforeSending = { sender.calls += "ready" },
                onSent = { sender.calls += "sent" },
            )
        }
    }

    private fun message(items: List<AttachedMedia>) = AttachmentsMessage(place, items, "Hi", null, AN_EVENT_ID, draft)

    private fun image(id: String) = item(id, anImageMediaInfo())

    private fun item(id: String, info: MediaInfo) = AttachedMedia(
        media = Attachment.Media(LocalMedia(mockk<Uri>(name = id) { every { path } returns id }, info)),
        id = id,
    )

    private class RecordingSender(
        private val unsendable: Set<String> = emptySet(),
        val preparing: CompletableDeferred<Unit>? = null,
    ) : MediaSender by FakeMediaSender() {
        val calls = mutableListOf<String>()

        override suspend fun preProcessMedia(
            uri: Uri,
            mimeType: String,
            into: TempDirectory,
            mediaOptimizationConfig: MediaOptimizationConfig,
        ): Result<MediaUploadInfo> {
            calls += "prepare ${uri.path}"
            preparing?.await()
            return Result.success(MediaUploadInfo.AnyFile(File(uri.path!!), FileInfo(MimeTypes.Any, 1, null, null)))
        }

        override suspend fun sendPreProcessedMedia(
            mediaUploadInfo: MediaUploadInfo,
            caption: String?,
            formattedCaption: String?,
            inReplyToEventId: EventId?,
            album: OutgoingAlbum?,
        ): Result<Unit> {
            val name = mediaUploadInfo.file.name
            if (name in unsendable) return Result.failure(Exception("Not sent"))
            calls += "send $name $caption $inReplyToEventId"
            return Result.success(Unit)
        }
    }
}
