/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.telemat.FakeAccountDataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.plus
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
class TelematTest {
    private val store = FakeAccountDataStore()

    private fun TestScope.eager() = backgroundScope + UnconfinedTestDispatcher(testScheduler)

    private fun TestScope.document() = AccountDataDocument("t", store, eager())

    @Test
    fun `an own change coming back late doesn't undo the next one`() = runTest {
        val settings = AccountSettings(AccountDataDocument("s", store, eager()), eager())
        settings.changeQuickReplies { it + "One" }
        val first = store.contents.getValue("s")
        settings.changeQuickReplies { it + "Two" }
        val second = store.contents.getValue("s")
        store.sync("s", first)
        assertThat(settings.flow.value.quickReplies).containsExactly("One", "Two").inOrder()
        store.sync("s", second)
        store.sync("s", """{"quick_replies":["Three"]}""")
        assertThat(settings.flow.value.quickReplies).containsExactly("Three")
    }

    @Test
    fun `a change that fails isn't kept, and other fields are`() = runTest {
        store.contents["s"] = """{"web_only":1,"undo_send":"off"}"""
        val settings = AccountSettings(AccountDataDocument("s", store, eager()), eager())
        assertThat(settings.load().undoSend).isEqualTo(UndoSend.Off)
        store.setResult = Result.failure(Exception())
        assertThat(settings.setUndoSend(UndoSend.All).isFailure).isTrue()
        assertThat(settings.flow.value.undoSend).isEqualTo(UndoSend.Off)
        store.setResult = Result.success(Unit)
        settings.setNotifyHours("!a", NotifyHours(setOf(1), "22:00", "06:00"))
        settings.setNotifyHours(ALL_CHATS, NotifyHours())
        settings.setNotifyHours(ALL_CHATS, null)
        assertThat(store.contents["s"])
            .isEqualTo("""{"web_only":1,"undo_send":"off","notify_hours":{"!a":{"days":[1],"from":"22:00","to":"06:00"}}}""")
        assertThat(settings.flow.value.notifyHours).containsExactly("!a", NotifyHours(setOf(1), "22:00", "06:00"))
    }

    @Test
    fun `a change before the first sync doesn't replace what the account has`() = runTest {
        val settings = AccountSettings(AccountDataDocument("s", store, eager()), eager())
        store.awaitSyncedResult = { false }
        assertThat(settings.setUndoSend(UndoSend.All).isFailure).isTrue()
        assertThat(store.contents).isEmpty()
        store.awaitSyncedResult = {
            store.contents["s"] = """{"quick_replies":["One"]}"""
            true
        }
        settings.setUndoSend(UndoSend.All)
        assertThat(store.contents["s"]).isEqualTo("""{"quick_replies":["One"],"undo_send":"all"}""")
    }

    @Test
    fun `chats with the same number are one person, unless taken apart`() {
        val chats = listOf(PersonChat("a", "1"), PersonChat("b", "1"), PersonChat("c", null), PersonChat("d", "2"))
        assertThat(groupChats(chats, StoredPeople()).keys).containsExactly("a", "b")
        assertThat(groupChats(chats, StoredPeople(separate = listOf("b" to "a")))).isEmpty()
        val byHand = groupChats(chats, StoredPeople(people = listOf(listOf("b", "c", "gone"))))
        assertThat(byHand.getValue("a")).containsExactly("a", "b", "c")
        assertThat(byHand).doesNotContainKey("d")
    }

    @Test
    fun `people put together and taken apart, and back`() = runTest {
        val rooms = MutableStateFlow(
            listOf("!a:x" to "WhatsApp private chat · +431", "!b:x" to "Telegram private chat · @b · +431", "!c:x" to "Signal private chat")
                .map { (id, topic) -> aRoomSummary(roomId = RoomId(id), topic = topic) }
        )
        val (a, b, c) = rooms.value.map { it.roomId }
        val people = People(AccountDataDocument("p", store, eager()), rooms, eager())
        assertThat(people.chatsOf(b)).containsExactly(a, b)
        val undoJoin = people.setChats(c, listOf(a, b)).getOrThrow()
        assertThat(people.chatsOf(c)).containsExactly(a, b, c)
        undoJoin()
        assertThat(people.chatsOf(c)).containsExactly(c)
        val undoSeparate = people.setChats(a, emptyList()).getOrThrow()
        assertThat(people.groups.value).isEmpty()
        undoSeparate()
        assertThat(people.chatsOf(a)).containsExactly(a, b)
    }

    @Test
    fun `one taken out of a person's chats stays out, and other people stay as they are`() {
        val chats = listOf(PersonChat("a", "1"), PersonChat("b", "1"), PersonChat("c", null), PersonChat("d", null))
        val others = StoredPeople(people = listOf(listOf("x", "y")), separate = listOf("x" to "z"))
        val all = others.withChats(had = listOf("a", "b"), now = listOf("a", "b", "c", "d"))
        assertThat(groupChats(chats, all).getValue("a")).containsExactly("a", "b", "c", "d")
        val without = all.withChats(had = listOf("a", "b", "c", "d"), now = listOf("a", "c", "d"))
        assertThat(groupChats(chats, without).getValue("a")).containsExactly("a", "c", "d")
        assertThat(without.people).contains(listOf("x", "y"))
        assertThat(without.separate).contains("x" to "z")
    }

    @Test
    fun `reminders, the due and timed ones first`() = runTest {
        val rooms = MutableStateFlow(emptyList<RoomSummary>())
        var now = 10L
        val reminders = Reminders(document(), rooms, eager()) { now }
        val room = RoomId("!a:x")
        val (one, two, three) = listOf("\$1", "\$2", "\$3").map(::EventId)
        reminders.set(room, one, null)
        reminders.set(room, two, 50)
        reminders.set(room, three, 20)
        assertThat(reminders.state.value.all.map { it.eventId }).containsExactly(three, two, one).inOrder()
        assertThat(reminders.state.value.of(three)?.isDue(20)).isTrue()
        now = 30
        val undo = reminders.setNoAnswer(listOf(room)).getOrThrow()
        assertThat(reminders.state.value.of(one)).isNull()
        assertThat(reminders.state.value.of(two)).isNotNull()
        assertThat(reminders.state.value.noAnswer).containsExactly(room, 30L)
        undo()
        assertThat(reminders.state.value.of(one)).isEqualTo(Reminder(one, room, null, 10))
        assertThat(reminders.state.value.noAnswer).isEmpty()
    }

    @Test
    fun `anything written in a one-to-one chat answers its only mark`() = runTest {
        val room = RoomId("!a:x")
        fun roomWith(isOwn: Boolean, timestamp: Long) =
            listOf(aRoomSummary(roomId = room, topic = "Signal private chat", latestEvent = aRemoteLatestEvent(isOwn = isOwn, timestamp = timestamp)))
        val rooms = MutableStateFlow(roomWith(isOwn = true, timestamp = 5))
        val reminders = Reminders(document(), rooms, eager()) { 10 }
        reminders.set(room, EventId("\$1"), null)
        rooms.value = roomWith(isOwn = false, timestamp = 20)
        assertThat(reminders.state.value.all).hasSize(1)
        rooms.value = roomWith(isOwn = true, timestamp = 20)
        assertThat(reminders.state.value.all).isEmpty()
    }

    @Test
    fun `the times offered`() {
        val zone = ZoneId.of("Europe/Prague")
        fun presets(time: String) = LocalDateTime.parse(time).atZone(zone).toInstant().toEpochMilli().let { reminderPresets(it, zone) }.map { it.first }
        assertThat(presets("2026-12-31T11:00")).containsExactly("In 1 hour", "This evening", "Tomorrow morning", "Next Monday").inOrder()
        // A Sunday evening: Monday is tomorrow.
        assertThat(presets("2027-01-03T19:45")).containsExactly("In 1 hour", "Tomorrow morning").inOrder()
    }

    @Test
    fun `hours to notify`() {
        fun at(day: Int, time: String) = LocalDateTime.parse("2027-01-0${3 + day}T$time") // The 4th is a Monday.
        val office = NotifyHours()
        assertThat(office.isWithin(at(1, "09:00"))).isTrue()
        assertThat(office.isWithin(at(1, "18:00"))).isFalse()
        assertThat(office.isWithin(at(6, "10:00"))).isFalse()
        val night = NotifyHours(setOf(5), "22:00", "06:00")
        assertThat(night.isWithin(at(5, "23:00"))).isTrue()
        assertThat(night.isWithin(at(6, "05:59"))).isTrue()
        assertThat(night.isWithin(at(5, "05:00"))).isFalse()
        assertThat(office.describe()).isEqualTo("Mon–Fri, 09:00–18:00")
        assertThat(NotifyHours(setOf(1, 3, 4), "08:00", "08:00").describe()).isEqualTo("Mon, Wed, Thu, all day")
        val hours = mapOf(ALL_CHATS to office, "!work" to night)
        assertThat(hours.isQuiet(setOf("!other"), at(1, "10:00"))).isFalse()
        assertThat(hours.isQuiet(setOf("!work"), at(1, "10:00"))).isTrue()
        assertThat(emptyMap<String, NotifyHours>().isQuiet(emptySet(), at(1, "10:00"))).isFalse()
    }
}
