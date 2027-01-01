/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.voicemessages.save.messageFileName
import io.element.android.features.messages.impl.voicemessages.save.originalExtension
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.mediaviewer.api.batch.BatchFile

/** Whether a message has files of its own, to share with another app or to save. */
fun TimelineItemEventContent.hasFiles(): Boolean =
    this is TimelineItemEventContentWithAttachment && this !is TimelineItemStickerContent ||
        this is TimelineItemGalleryContent ||
        this is TimelineItemAttachmentsContent

/** How many files a message has. */
fun TimelineItemEventContent.fileCount(): Int = when (this) {
    is TimelineItemGalleryContent -> items.size
    is TimelineItemAttachmentsContent -> attachments.size
    else -> if (hasFiles()) 1 else 0
}

/** The files of a message, every one of an album. */
fun TimelineItem.Event.files(): List<BatchFile> = when (val content = content) {
    is TimelineItemGalleryContent -> content.items.map { BatchFile(it.mediaSource, it.filename, it.mimeType) }
    is TimelineItemAttachmentsContent -> content.attachments.map { BatchFile(it.mediaSource, it.filename, it.mimeType) }
    is TimelineItemStickerContent -> emptyList()
    // Most of these have no name of their own, or all the same.
    is TimelineItemVoiceContent -> listOf(content.toFile(named("Voice message", content.originalExtension())))
    is TimelineItemVideoContent -> listOf(
        content.toFile(if (content.isRound) named("Video message", content.originalExtension()) else content.filename)
    )
    is TimelineItemEventContentWithAttachment -> listOf(content.toFile(content.filename))
    else -> emptyList()
}

private fun TimelineItem.Event.named(kind: String, extension: String) =
    messageFileName(kind, senderProfile.getDisplayName(), sentTimeMillis, extension)

private fun TimelineItemEventContentWithAttachment.toFile(name: String) = BatchFile(mediaSource, name, mimeType)
