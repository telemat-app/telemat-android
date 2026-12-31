/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.unanswered

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.telemat.Reminder
import io.element.android.libraries.matrix.api.telemat.RemindersState
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import org.junit.Test
import kotlin.time.Duration.Companion.days

class UnansweredTest {
    private val now = 100.days.inWholeMilliseconds
    private val direct = aRoomInfo(isDm = true, activeMembersCount = 2)

    private fun chat(at: Long = now - 1000, isOwn: Boolean = false, info: RoomInfo = direct): RoomSummary =
        aRoomSummary(info, aRemoteLatestEvent(content = aMessageContent("Hi"), timestamp = at, isOwn = isOwn))

    @Test
    fun `someone waits when theirs is the last message`() {
        val none = RemindersState()
        assertThat(chat().isUnanswered(none, now)).isTrue()
        assertThat(chat(isOwn = true).isUnanswered(none, now)).isFalse()
        assertThat(chat(at = now - 31.days.inWholeMilliseconds).isUnanswered(none, now)).isFalse()
        assertThat(chat(info = aRoomInfo(isDirect = false, activeMembersCount = 5)).isUnanswered(none, now)).isFalse()
    }

    @Test
    fun `not when it needs no answer, until they write again`() {
        val state = RemindersState(noAnswer = mapOf(A_ROOM_ID to now - 1000))
        assertThat(chat().isUnanswered(state, now)).isFalse()
        assertThat(chat(at = now - 500).isUnanswered(state, now)).isTrue()
    }

    @Test
    fun `any chat with a message to answer waits`() {
        val state = RemindersState(all = listOf(Reminder(EventId("\$a"), A_ROOM_ID, at = null, created = 1)))
        assertThat(chat(isOwn = true).isUnanswered(state, now)).isTrue()
    }

    @Test
    fun `calls count by how they went`() {
        fun turn(body: String, isOwn: Boolean = false) = turnAfter(aMessageContent(body, messageType = NoticeMessageType(body, null)), isOwn)
        assertThat(turn("Call missed")).isEqualTo(Turn.Mine)
        assertThat(turn("Call ended (2 minutes)")).isEqualTo(Turn.Theirs)
        assertThat(turn("Started a video call")).isNull()
        assertThat(turn("Someone joined")).isNull()
    }
}
