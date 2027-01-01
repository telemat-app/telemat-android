/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.deleted

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.coroutines.flow.StateFlow

/**
 * A deleted message as it was.
 *
 * @param text what it said last, or a file's caption. Null for none, or when [isUnreadable].
 * @param isUnreadable it's encrypted, and this device doesn't have its key.
 */
data class DeletedMessage(
    val eventId: EventId,
    val sender: UserId,
    val sentAtMillis: Long,
    val wasEdited: Boolean,
    val deletedBy: UserId,
    val deletedAtMillis: Long,
    val text: String?,
    val file: DeletedFile?,
    val isUnreadable: Boolean,
)

data class DeletedFile(
    val name: String,
    val mimeType: String,
    val size: Long?,
    val source: MediaSource,
    val thumbnail: MediaSource?,
)

/**
 * Copies of the messages deleted in the user's chats, which the homeserver keeps for them alone if they want it
 * (telemat-server, keep_deleted.py).
 */
interface DeletedMessagesService {
    /** Whether they are kept, unless the user's settings say otherwise. Null where the homeserver can't keep them. */
    val isOnByDefault: StateFlow<Boolean?>

    /** Whether the user has copies, also if none are kept any more. */
    val hasCopies: Boolean

    suspend fun refresh()

    /** The message as it was, or null if there's no copy. */
    suspend fun get(roomId: RoomId, eventId: EventId): Result<DeletedMessage?>

    /** Deletes the copy of one message, or with null, of all, for good. */
    suspend fun erase(eventId: EventId?): Result<Unit>
}
