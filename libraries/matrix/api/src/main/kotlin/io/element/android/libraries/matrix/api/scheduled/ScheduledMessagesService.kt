/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.scheduled

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.GalleryItemInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.coroutines.flow.StateFlow

/**
 * A message the homeserver sends later, like Telegram's scheduled messages ([MSC4140] delayed events).
 *
 * @param delayId of the first event the homeserver holds for it: each file is one.
 * @param body the text, or the caption of files, empty for none. Null for one scheduled encrypted on another device,
 * whose text this one can't read.
 * @param sendAtMillis when the homeserver sends it.
 * @param files the photos, videos and files, in the order they're sent.
 *
 * [MSC4140]: https://github.com/matrix-org/matrix-spec-proposals/pull/4140
 */
data class ScheduledMessage(
    val delayId: String,
    val roomId: RoomId,
    val body: String?,
    val sendAtMillis: Long,
    val files: List<ScheduledFile> = emptyList(),
)

/** @param preview a small picture of it, if it has any. */
data class ScheduledFile(
    val name: String,
    val kind: Kind,
    val preview: MediaSource?,
) {
    enum class Kind { Photo, Video, Other }
}

/** What a scheduled message belongs to: the thread it's in and the message it answers, if any. */
data class ScheduledRelation(
    val threadRoot: ThreadId? = null,
    val inReplyTo: EventId? = null,
    val inReplyToSender: UserId? = null,
)

/** A file on the homeserver that no message has yet. */
@JvmInline
value class UploadedFile(val content: String)

/** The user's scheduled messages. The homeserver keeps them, so every device sees and can change them. */
interface ScheduledMessagesService {
    /** Every scheduled message, soonest first, as of the last [refresh]. */
    val messages: StateFlow<List<ScheduledMessage>>

    suspend fun refresh(): Result<Unit>

    /** Has the homeserver send a text message at [sendAtMillis]; encrypted now when the room is. */
    suspend fun schedule(
        roomId: RoomId,
        body: String,
        htmlBody: String?,
        sendAtMillis: Long,
        relation: ScheduledRelation = ScheduledRelation(),
    ): Result<Unit>

    /** Uploads files to be scheduled, all of them or none; encrypted when the room is. The caption is the last one's. */
    suspend fun uploadFiles(
        roomId: RoomId,
        files: List<GalleryItemInfo>,
        caption: String?,
        formattedCaption: String?,
    ): Result<List<UploadedFile>>

    /** Has the homeserver send files at [sendAtMillis], as one message here. If it can't, they are deleted there. */
    suspend fun scheduleFiles(
        roomId: RoomId,
        files: List<UploadedFile>,
        sendAtMillis: Long,
        relation: ScheduledRelation = ScheduledRelation(),
    ): Result<Unit>

    /**
     * Changes a scheduled message's text or time. The homeserver can't change one, so a new one is scheduled, then
     * the old one cancelled: the message is never lost. If that one can't be, e.g. as it was just sent, the new one is
     * taken back, so that it isn't sent twice.
     */
    suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit>

    /** Deletes a message before it's sent, and its files. */
    suspend fun cancel(delayId: String): Result<Unit>

    suspend fun sendNow(delayId: String): Result<Unit>
}
