/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.unanswered

import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.RemindersState
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import kotlin.time.Duration.Companion.days

/** Older ones aren't waited for any more. */
private val WAITING_MS = 30.days.inWholeMilliseconds

// What the bridges write about calls, as notices.
private val CALL_ENDED = Regex("^(?:Video call|Call) (ended|missed|rejected|disconnected)(?: \\(.+\\))?$")
private val CALL_ELSEWHERE = Regex("^Incoming (?:video )?call\\. Use the WhatsApp app to answer\\.$")
private val CALL_STARTED = Regex("^Started a (?:video )?call$")

internal enum class Turn { Mine, Theirs }

/** Whose turn it is after an event: the other's when the user wrote it, the user's when the other did. */
internal fun turnAfter(content: EventContent, isOwn: Boolean): Turn? {
    val afterMessage = if (isOwn) Turn.Theirs else Turn.Mine
    return when (content) {
        is MessageContent -> {
            val body = content.body.trim()
            val call = CALL_ENDED.find(body)?.groupValues?.get(1)
            when {
                // Someone who couldn't be reached waits; after a call that was held nobody does.
                call != null -> if (call == "missed" && !isOwn) Turn.Mine else Turn.Theirs
                CALL_ELSEWHERE.matches(body) -> Turn.Theirs
                content.type is NoticeMessageType || CALL_STARTED.matches(body) -> null
                else -> afterMessage
            }
        }
        is StickerContent, is PollContent, is UnableToDecryptContent -> afterMessage
        else -> null
    }
}

/**
 * Whether someone waits for the user's answer in a chat: a one-to-one chat whose last message is the other's, read or
 * not, or any chat with a message marked as to be answered.
 */
internal fun RoomSummary.isUnanswered(reminders: RemindersState, now: Long = System.currentTimeMillis()): Boolean {
    if (roomId in reminders.roomsToAnswer) return true
    val latest = latestEvent as? LatestEventValue.Remote ?: return false
    return info.isOneToOne &&
        turnAfter(latest.content, latest.isOwn) == Turn.Mine &&
        latest.timestamp > now - WAITING_MS &&
        latest.timestamp > (reminders.noAnswer[roomId] ?: 0)
}
