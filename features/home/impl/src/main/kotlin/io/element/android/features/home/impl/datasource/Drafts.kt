/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.draft.DraftSync.UnsentDraft

/**
 * The chats, newest first, with what's unsent in them: a chat with something written goes up to where it was written,
 * like in Telegram. Pinned ones keep their place.
 *
 * @param drafted rows of the chats with a draft, also of those further down the list than it's loaded.
 * @param isPinned whether a chat stays where it is, above the others.
 */
internal fun List<RoomListRoomSummary>.withDrafts(
    drafts: Map<RoomId, UnsentDraft>,
    drafted: List<RoomListRoomSummary>,
    isPinned: (RoomListRoomSummary) -> Boolean,
    formatTime: (Long) -> String?,
): List<RoomListRoomSummary> {
    fun RoomListRoomSummary.withDraft(): RoomListRoomSummary {
        val draft = drafts[roomId] ?: return if (this.draft == null) this else copy(draft = null)
        val isNewer = draft.writtenAtMillis > (latestEventTimestamp ?: 0)
        return if (isNewer) {
            copy(draft = draft.text, latestEventTimestamp = draft.writtenAtMillis, timestamp = formatTime(draft.writtenAtMillis))
        } else {
            copy(draft = draft.text)
        }
    }

    val here = associateBy { it.roomId }
    val moving = (drafted.map { here[it.roomId] ?: it } + filter { it.roomId in drafts })
        .distinctBy { it.roomId }
        .filter { it.roomId in drafts && !isPinned(it) }
        .map { it.withDraft() }
        .sortedByDescending { it.latestEventTimestamp ?: 0 }
    val movingIds = moving.map { it.roomId }.toSet()
    val result = filter { it.roomId !in movingIds }.map { it.withDraft() }.toMutableList()
    var from = 0
    for (room in moving) {
        val index = (from..result.lastIndex).firstOrNull { !isPinned(result[it]) && (result[it].latestEventTimestamp ?: 0) < (room.latestEventTimestamp ?: 0) }
            ?: result.size
        result.add(index, room)
        from = index + 1
    }
    return result
}
