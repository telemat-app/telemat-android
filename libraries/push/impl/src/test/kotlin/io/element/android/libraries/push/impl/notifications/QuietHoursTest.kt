/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.timeline.item.event.EventType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.telemat.FakeAccountDataStore
import io.element.android.libraries.push.impl.notifications.fixtures.aNotifiableMessageEvent
import io.element.android.libraries.push.impl.notifications.fixtures.anInviteNotifiableEvent
import io.element.android.libraries.push.impl.reminders.DigestStore
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class QuietHoursTest {
    private val message = aNotifiableMessageEvent()
    private val call = aNotifiableMessageEvent(type = EventType.RTC_NOTIFICATION)
    private val invite = anInviteNotifiableEvent()

    @Test
    fun `only calls and invites notify outside the hours`() = runTest {
        // A Saturday.
        val quietHours = quietHours(LocalDateTime.of(2027, 1, 2, 12, 0))
        assertThat(quietHours.withoutQuiet(listOf(message, call, invite))).containsExactly(call, invite)
    }

    @Test
    fun `everything notifies within the hours, and without any`() = runTest {
        val monday = LocalDateTime.of(2027, 1, 4, 12, 0)
        assertThat(quietHours(monday).withoutQuiet(listOf(message))).containsExactly(message)
        assertThat(quietHours(LocalDateTime.of(2027, 1, 2, 12, 0), "{}").withoutQuiet(listOf(message))).containsExactly(message)
    }

    @Test
    fun `only favourites notify while the user focuses, and calls`() = runTest {
        val focus = """{"calm":{"focus":{"on":true}}}"""
        val noon = LocalDateTime.of(2027, 1, 4, 12, 0)
        assertThat(quietHours(noon, focus).withoutQuiet(listOf(message, call))).containsExactly(call)
        assertThat(quietHours(noon, focus, isFavorite = true).withoutQuiet(listOf(message, call))).containsExactly(message, call)
    }

    @Test
    fun `groups wait to notify together, but not people and mentions`() = runTest {
        val digest = """{"calm":{"digest":["09:00","15:00"]}}"""
        val noon = LocalDateTime.of(2027, 1, 4, 12, 0)
        val fromPerson = aNotifiableMessageEvent().copy(roomIsDm = true)
        val mention = aNotifiableMessageEvent(hasMentionOrReply = true)
        assertThat(quietHours(noon, digest).withoutQuiet(listOf(message, fromPerson, mention, call))).containsExactly(fromPerson, mention, call)
        verify(exactly = 1) { digestStore.add(message.sessionId, message.roomId, any()) }
    }

    private val digestStore = mockk<DigestStore>(relaxed = true)

    private fun TestScope.quietHours(
        time: LocalDateTime,
        settings: String = """{"notify_hours":{"all":{"days":[1,2,3,4,5],"from":"09:00","to":"18:00"}}}""",
        isFavorite: Boolean = false,
    ) = QuietHours(
        matrixClientProvider = FakeMatrixClientProvider {
            Result.success(
                FakeMatrixClient(
                    sessionCoroutineScope = backgroundScope,
                    accountDataStore = FakeAccountDataStore(mutableMapOf("app.telemat.settings" to settings)),
                ).apply {
                    givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(initialRoomInfo = aRoomInfo(isDm = false, isFavorite = isFavorite)))
                }
            )
        },
        clock = FakeSystemClock(time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()),
        digestStore = digestStore,
    )
}
