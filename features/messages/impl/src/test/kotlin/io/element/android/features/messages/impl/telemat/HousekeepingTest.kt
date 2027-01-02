/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.MembershipChange
import io.element.android.libraries.matrix.api.timeline.item.event.OtherState
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.virtual.VirtualTimelineItem
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import org.junit.Test

class HousekeepingTest {
    private val bot = UserId("@telegrambot:x")
    private val me = UserId("@me:x")
    private val anna = UserId("@telegram_1:x")
    private val hour = 3_600_000L

    private val made = event("made", bot, StateContent("", OtherState.RoomCreate), 0)
    private val invited = event("invited", bot, joined(me), 1)
    private val firstMember = event("member", anna, joined(anna), 2)
    private val message = event("message", anna, aMessageContent(), hour)
    private val newMember = event("new", anna, joined(anna), 2 * hour)
    private val named = event("named", bot, StateContent("", OtherState.RoomName("New name")), 3 * hour)
    private val all = listOf(day(1), made, invited, firstMember, day(2), message, newMember, day(3), named)

    @Test
    fun `a bridged group shows who came later, and nothing of what the bridge did, nor its empty days`() {
        val group = aRoomInfo(roomCreators = listOf(bot), isDm = false, topic = null)
        assertThat(all.withoutHousekeeping(group, me)).containsExactly(day(2), message, newMember).inOrder()
    }

    @Test
    fun `a bridged private chat has only its messages`() {
        val chat = aRoomInfo(roomCreators = listOf(bot), isDm = true, topic = "Telegram private chat")
        assertThat(all.withoutHousekeeping(chat, me)).containsExactly(day(2), message).inOrder()
    }

    @Test
    fun `a chat on Matrix has everything`() {
        assertThat(all.withoutHousekeeping(aRoomInfo(roomCreators = listOf(me)), me)).isEqualTo(all)
    }

    private fun joined(who: UserId) = RoomMembershipContent(who, "Name", MembershipChange.JOINED, reason = null)

    private fun day(number: Long) = MatrixTimelineItem.Virtual(UniqueId("day$number"), VirtualTimelineItem.DayDivider(number))

    private fun event(id: String, sender: UserId, content: EventContent, at: Long) =
        MatrixTimelineItem.Event(UniqueId(id), anEventTimelineItem(sender = sender, timestamp = at, content = content))
}
