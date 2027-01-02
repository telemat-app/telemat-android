/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.draft

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The drafts of the user's devices kept the same, Telemat for Android and the web's tabs alike: a changed draft goes,
 * end-to-end encrypted, to the user's other devices as an `org.interferolog.draft` to-device message, and the newest
 * one wins. The homeserver only passes them on.
 */
interface DraftSync {
    /** Starts taking in the drafts of the other devices, for the session's life. */
    fun start()

    /** The text the composer of a room starts with, so it isn't taken for a change to send. */
    fun noteText(roomId: RoomId, text: String)

    /** The composer's text of a room changed: sent to the other devices a moment after the last change. */
    fun publish(roomId: RoomId, text: String)

    /** Drafts of a room from the other devices, as they come: the text before and the new one. */
    fun remoteDrafts(roomId: RoomId): Flow<RemoteDraft>

    /**
     * The chats with something written and not sent, for the chat list. A draft is here once its chat is left, so that
     * the list doesn't move while one types.
     */
    val unsent: StateFlow<Map<RoomId, UnsentDraft>>

    /** What a room's composer has as the room is left; blank for nothing. */
    fun settle(roomId: RoomId, text: String)

    /** @param text in one line. */
    data class UnsentDraft(val text: String, val writtenAtMillis: Long)

    data class RemoteDraft(val previousText: String, val text: String)
}
