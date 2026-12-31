/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.InReplyTo
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName

/** What a message says, in a line. */
data class MessageExcerpt(val senderId: UserId, val senderName: String, val text: String)

/** A message by its ID, from the store or the server; null when it can't be read. */
suspend fun MatrixClient.messageExcerpt(roomId: RoomId, eventId: EventId): MessageExcerpt? {
    val room = getJoinedRoom(roomId) ?: return null
    val message = try {
        room.liveTimeline.loadReplyDetails(eventId)
    } finally {
        room.close()
    }
    if (message !is InReplyTo.Ready) return null
    return MessageExcerpt(
        senderId = message.senderId,
        senderName = message.senderProfile.getDisambiguatedDisplayName(message.senderId),
        text = message.content.excerpt() ?: return null,
    )
}

internal fun EventContent.excerpt(): String? = when (this) {
    is MessageContent -> when (val type = type) {
        is ImageMessageType -> type.caption ?: "Photo"
        is VideoMessageType -> type.caption ?: "Video"
        is VoiceMessageType -> type.caption ?: "Voice message"
        is AudioMessageType -> type.caption ?: type.filename
        is FileMessageType -> type.caption ?: type.filename
        is LocationMessageType -> "Location"
        else -> body
    }.trim()
    is StickerContent -> "Sticker"
    is PollContent -> question
    is RedactedContent -> "Deleted message"
    else -> null
}
