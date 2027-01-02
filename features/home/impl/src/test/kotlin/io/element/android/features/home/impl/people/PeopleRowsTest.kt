/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import org.junit.Test

class PeopleRowsTest {
    private fun chat(id: String, at: Long, unread: Long = 0, mode: RoomNotificationMode? = null, name: String = id) =
        aRoomListRoomSummary(id = "!$id:s", name = name, numberOfUnreadMessages = unread, notificationMode = mode).copy(latestEventTimestamp = at)

    private val whatsapp = chat("wa", 3, unread = 2, name = "+4201")
    private val other = chat("other", 2)
    private val telegram = chat("tg", 1, unread = 3, name = "Anna")
    private val chats = listOf(whatsapp, other, telegram)
    private val chatsOf = listOf(whatsapp, telegram).let { person -> person.associate { it.roomId to person } }

    @Test
    fun `a person's chats are one row, where the newest is`() {
        val rows = chats.byPerson(chatsOf, null)
        assertThat(rows.map { it.roomId }).containsExactly(whatsapp.roomId, other.roomId).inOrder()
        assertThat(rows[0].name).isEqualTo("Anna")
        assertThat(rows[0].numberOfUnreadMessages).isEqualTo(whatsapp.numberOfUnreadMessages)
        assertThat(rows[0].personChats.map { it.roomId }).containsExactly(whatsapp.roomId, telegram.roomId).inOrder()
        assertThat(rows[1].personChats).isEmpty()
    }

    @Test
    fun `a messenger's tab has only its own chats, and the archive its own`() {
        assertThat(chats.byPerson(chatsOf, setOf(whatsapp.roomId, other.roomId))).isEqualTo(chats)
        val archived = telegram.copy(isLowPriority = true)
        val mixed = listOf(whatsapp, archived).let { person -> person.associate { it.roomId to person } }
        assertThat(listOf(whatsapp, other).byPerson(mixed, null)).containsExactly(whatsapp, other).inOrder()
    }

    @Test
    fun `in the search a person is one row with all their chats, also archived ones and those it didn't find`() {
        val archived = telegram.copy(isLowPriority = true)
        val person = listOf(whatsapp, archived).let { person -> person.associate { it.roomId to person } }
        val rows = listOf(archived, other).byPerson(person, null, withArchived = true)
        assertThat(rows.map { it.roomId }).containsExactly(whatsapp.roomId, other.roomId).inOrder()
        assertThat(rows[0].personChats.map { it.roomId }).containsExactly(whatsapp.roomId, telegram.roomId).inOrder()
    }

    @Test
    fun `the range on screen is of the single chats`() {
        val rows = chats.byPerson(chatsOf, null)
        assertThat(ungroupedRange(0..0, rows, chats)).isEqualTo(0..0)
        assertThat(ungroupedRange(1..1, rows, chats)).isEqualTo(1..2)
        assertThat(ungroupedRange(0..1, chats, chats)).isEqualTo(0..1)
    }
}
