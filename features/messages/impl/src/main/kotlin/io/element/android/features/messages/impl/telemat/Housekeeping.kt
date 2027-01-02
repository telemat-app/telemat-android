/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.telemat.isBridgeBot
import io.element.android.libraries.matrix.api.telemat.isBridged
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.MembershipChange
import io.element.android.libraries.matrix.api.timeline.item.event.OtherState
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileChangeContent
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem
import kotlin.time.Duration.Companion.minutes

// How long after a bridged group was made its members still come in, as the bridge adds them.
private val SETTING_UP = 10.minutes.inWholeMilliseconds

/**
 * The timeline without what a bridge does to keep a chat on Matrix like the one on its messenger: making the room,
 * inviting, setting its name. Nobody in the chat did it, so it isn't shown. Someone joining or leaving a group is.
 * The same as the web's housekeeping.ts.
 *
 * @receiver the items, from the oldest one.
 */
internal fun List<MatrixTimelineItem>.withoutHousekeeping(info: RoomInfo, me: UserId): List<MatrixTimelineItem> {
    if (!info.isBridged) return this
    val made = firstNotNullOfOrNull { item ->
        (item as? MatrixTimelineItem.Event)?.event?.takeIf { (it.content as? StateContent)?.content is OtherState.RoomCreate }
    }?.timestamp ?: 0
    val kept = filterNot { it is MatrixTimelineItem.Event && it.event.isHousekeeping(info, me, made) }
    if (kept.size == size) return this
    // A day on which nothing else happened.
    return kept.filterIndexed { index, item ->
        !item.isDay() || (index + 1..kept.lastIndex).map { kept[it] }.firstOrNull { !it.isReadMarker() }?.isDay() == false
    }
}

private fun EventTimelineItem.isHousekeeping(info: RoomInfo, me: UserId, made: Long): Boolean {
    val content = content
    if (content !is StateContent && content !is RoomMembershipContent && content !is ProfileChangeContent) return false
    if (sender.isBridgeBot || info.isOneToOne || timestamp < made + SETTING_UP) return true
    return content is RoomMembershipContent && content.userId == me && content.change in OWN_JOINS
}

private val OWN_JOINS = setOf(MembershipChange.JOINED, MembershipChange.INVITATION_ACCEPTED)

private fun MatrixTimelineItem.isDay() = this is MatrixTimelineItem.Virtual && virtual is VirtualTimelineItem.DayDivider

private fun MatrixTimelineItem.isReadMarker() = this is MatrixTimelineItem.Virtual && virtual is VirtualTimelineItem.ReadMarker
