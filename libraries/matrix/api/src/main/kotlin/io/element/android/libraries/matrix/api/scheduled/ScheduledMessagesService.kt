/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.scheduled

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.StateFlow

/**
 * A message the homeserver sends later, like Telegram's scheduled messages ([MSC4140] delayed events).
 *
 * @param body the text, or null for one scheduled encrypted on another device, whose text this one can't read.
 * @param sendAtMillis when the homeserver sends it.
 *
 * [MSC4140]: https://github.com/matrix-org/matrix-spec-proposals/pull/4140
 */
data class ScheduledMessage(
    val delayId: String,
    val roomId: RoomId,
    val body: String?,
    val sendAtMillis: Long,
)

/** The user's scheduled messages. The homeserver keeps them, so every device sees and can change them. */
interface ScheduledMessagesService {
    /** Every scheduled message, soonest first, as of the last [refresh]. */
    val messages: StateFlow<List<ScheduledMessage>>

    suspend fun refresh(): Result<Unit>

    /** Has the homeserver send a text message at [sendAtMillis]; encrypted now when the room is. */
    suspend fun schedule(roomId: RoomId, body: String, htmlBody: String?, sendAtMillis: Long): Result<Unit>

    /**
     * Changes a scheduled message's text or time. The homeserver can't change one, so a new one is scheduled, then
     * the old one cancelled: the message is never lost, at worst it's there twice.
     */
    suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit>

    suspend fun cancel(delayId: String): Result<Unit>

    suspend fun sendNow(delayId: String): Result<Unit>
}
