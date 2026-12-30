/*
 * Copyright (c) 2026 Telemat.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

/** How long a chat shows as read without the server confirming it. */
private val CONFIRMATION_TIMEOUT = 20.seconds

/**
 * Telemat: the chats just read on this device. Their unread counts only change once the read receipt has gone to the
 * server and come back with the sync, which left the badge of a chat on for a while after opening it. Until then, or
 * until a newer message comes, the lists of rooms show these chats as read.
 */
internal class LocalReads(
    private val coroutineScope: CoroutineScope,
) {
    /** @property upTo the timestamp of the last event of the room when it was read. */
    class Read(val upTo: Long)

    private val latestEventTimestamps = ConcurrentHashMap<RoomId, Long>()
    private val _reads = MutableStateFlow<Map<RoomId, Read>>(emptyMap())
    val reads: StateFlow<Map<RoomId, Read>> = _reads.asStateFlow()

    /** To call with the rooms as the SDK has them, so that [onRead] knows up to where a room is read. */
    fun onSummaries(summaries: List<RoomSummary>) {
        summaries.forEach { summary -> summary.latestEventTimestamp?.let { latestEventTimestamps[summary.roomId] = it } }
    }

    fun onRead(roomId: RoomId) {
        val read = Read(upTo = latestEventTimestamps[roomId] ?: return)
        _reads.update { it + (roomId to read) }
        coroutineScope.launch {
            delay(CONFIRMATION_TIMEOUT)
            _reads.update { if (it[roomId] === read) it - roomId else it }
        }
    }

    /** The room could not be marked as read, or is marked as unread again. */
    fun forget(roomId: RoomId) {
        _reads.update { it - roomId }
    }
}

/** These rooms, without the unread counts of the ones in [reads]. */
internal fun List<RoomSummary>.withReads(reads: Map<RoomId, LocalReads.Read>): List<RoomSummary> {
    if (reads.isEmpty()) return this
    return map { summary ->
        val read = reads[summary.roomId]
        val timestamp = summary.latestEventTimestamp
        if (read == null || timestamp == null || timestamp > read.upTo) {
            summary
        } else {
            summary.copy(
                info = summary.info.copy(
                    numUnreadMessages = 0,
                    numUnreadNotifications = 0,
                    numUnreadMentions = 0,
                    isMarkedUnread = false,
                )
            )
        }
    }
}
