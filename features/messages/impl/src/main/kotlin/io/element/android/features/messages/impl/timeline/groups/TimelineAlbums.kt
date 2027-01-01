/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.groups

import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.event.BridgedCall
import io.element.android.features.messages.impl.timeline.model.event.GalleryItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeAnimatedImage
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import kotlinx.collections.immutable.toImmutableList

/**
 * Which photos and videos make one album.
 *
 * @param maxGapMillis photos sent this close to each other are taken to be one album.
 * @param maxSize the most items of one album.
 */
enum class AlbumRules(val maxGapMillis: Long, val maxSize: Int) {
    /** A client sends an album's items one after another; Telegram's albums hold up to 10 items. */
    Telegram(maxGapMillis = 3_000L, maxSize = 10),

    /** WhatsApp groups the photos someone sends one after another, however many. */
    WhatsApp(maxGapMillis = 60_000L, maxSize = 100),
}

/**
 * Shows photos and videos that one sender sent together, as separate events, as one gallery, like Telegram's albums.
 *
 * Telegram albums bridged before the bridge sent them as galleries, and photos sent together from clients that don't
 * send galleries, arrive as one event per item. The gallery is the oldest event of the album, with the items of all
 * of them: its actions, like replying or reacting, apply to that event.
 *
 * The items are ordered from the most recent one, as the timeline is.
 */
/** Leaves out the notices the bridge sends when a Telegram call starts ringing: the call is shown once it's over. */
internal fun List<TimelineItem>.withoutCallStartedNotices(): List<TimelineItem> = filterNot { item ->
    val content = (item as? TimelineItem.Event)?.content
    content is TimelineItemNoticeContent && BridgedCall.isCallStartedNotice(content.body)
}

internal fun List<TimelineItem>.withAlbumsMerged(rules: AlbumRules = AlbumRules.Telegram): List<TimelineItem> {
    val result = ArrayList<TimelineItem>(size)
    // The album being collected, from the most recent item.
    val album = ArrayList<TimelineItem.Event>()

    fun flush() {
        when (album.size) {
            0 -> Unit
            1 -> result.add(album.single())
            else -> result.add(album.toGallery())
        }
        album.clear()
    }

    for (item in this) {
        val event = item as? TimelineItem.Event
        if (event == null || !event.canBeInAlbum()) {
            flush()
            result.add(item)
            continue
        }
        val previous = album.lastOrNull()
        val fitsAlbum = previous != null &&
            album.size < rules.maxSize &&
            previous.senderId == event.senderId &&
            previous.sentTimeMillis - event.sentTimeMillis in 0..rules.maxGapMillis &&
            // An album has a single caption.
            (event.caption() == null || album.none { it.caption() != null })
        if (!fitsAlbum) flush()
        album.add(event)
    }
    flush()
    return result
}

private fun TimelineItem.Event.canBeInAlbum(): Boolean {
    val isVisualMedia = when (val content = content) {
        is TimelineItemImageContent -> !content.mimeType.isMimeTypeAnimatedImage()
        is TimelineItemVideoContent -> !content.isGif && !content.isRound
        else -> false
    }
    return isVisualMedia && inReplyTo == null && !failedToSend && deliveryFailure == null
}

private fun TimelineItem.Event.caption(): String? = when (val content = content) {
    is TimelineItemImageContent -> content.caption
    is TimelineItemVideoContent -> content.caption
    else -> null
}

/** [this] is ordered from the most recent event. */
private fun List<TimelineItem.Event>.toGallery(): TimelineItem.Event {
    val newest = first()
    val oldest = last()
    val chronological = asReversed()
    val captioned = chronological.firstOrNull { it.caption() != null }?.content
    val (caption, formattedCaption, htmlCaption, captionTree) = when (captioned) {
        is TimelineItemImageContent -> Caption(captioned.caption, captioned.formattedCaption, captioned.htmlCaption, captioned.captionTree)
        is TimelineItemVideoContent -> Caption(captioned.caption, captioned.formattedCaption, captioned.htmlCaption, captioned.captionTree)
        else -> Caption(null, null, null, null)
    }
    val gallery = TimelineItemGalleryContent(
        body = caption.orEmpty(),
        caption = caption,
        formattedCaption = formattedCaption,
        htmlCaption = htmlCaption,
        captionTree = captionTree,
        isEdited = false,
        items = chronological.mapNotNull { it.content.toGalleryItem() }.toImmutableList(),
        albumEventIds = chronological.mapNotNull { it.eventId }.toImmutableList(),
    )
    // The album starts its sender's group if its oldest item did, and ends it if its newest item did.
    val startsGroup = oldest.groupPosition.isNew()
    val endsGroup = newest.groupPosition == TimelineItemGroupPosition.Last || newest.groupPosition == TimelineItemGroupPosition.None
    val groupPosition = when {
        startsGroup && endsGroup -> TimelineItemGroupPosition.None
        startsGroup -> TimelineItemGroupPosition.First
        endsGroup -> TimelineItemGroupPosition.Last
        else -> TimelineItemGroupPosition.Middle
    }
    return oldest.copy(
        content = gallery,
        groupPosition = groupPosition,
        // Read receipts are on the most recent item.
        readReceiptState = newest.readReceiptState,
    )
}

private data class Caption(
    val caption: String?,
    val formattedCaption: CharSequence?,
    val htmlCaption: String?,
    val captionTree: DocumentNode?,
)

private fun TimelineItemEventContent.toGalleryItem(): GalleryItem? = when (this) {
    is TimelineItemImageContent -> GalleryItem(
        filename = filename,
        mimeType = mimeType,
        mediaSource = mediaSource,
        type = GalleryItem.Type.Image,
        thumbnailSource = thumbnailSource,
        width = width,
        height = height,
        thumbnailWidth = thumbnailWidth,
        thumbnailHeight = thumbnailHeight,
        blurhash = blurhash,
    )
    is TimelineItemVideoContent -> GalleryItem(
        filename = filename,
        mimeType = mimeType,
        mediaSource = mediaSource,
        type = GalleryItem.Type.Video,
        thumbnailSource = thumbnailSource,
        width = width,
        height = height,
        thumbnailWidth = thumbnailWidth,
        thumbnailHeight = thumbnailHeight,
        blurhash = blurHash,
        duration = duration,
    )
    else -> null
}
