/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import android.app.AlarmManager
import android.content.Context
import androidx.core.content.getSystemService
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.telemat.FakeAccountDataStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

private const val NOW = 1_800_000_000_000

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DefaultReminderAlarmsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val clock = FakeSystemClock(NOW)
    private val notifications = mockk<ReminderNotifications>(relaxed = true)
    private val store = ReminderStore(context)

    private fun reminders(vararg reminders: Pair<String, Long>) = "app.telemat.reminders" to
        reminders.joinToString(",", """{"reminders":{""", "}}") { (id, at) -> """"$id":{"room_id":"!a:s","at":$at,"created":1}""" }

    private suspend fun TestScope.client(accountData: FakeAccountDataStore) = FakeMatrixClient(
        sessionCoroutineScope = backgroundScope,
        accountDataStore = accountData,
        roomListService = FakeRoomListService().apply { postState(RoomListService.State.Running) },
    )

    private fun alarms(client: FakeMatrixClient) = DefaultReminderAlarms(
        context = context,
        store = store,
        notifications = notifications,
        matrixClientProvider = FakeMatrixClientProvider { Result.success(client) },
        sessionStore = InMemorySessionStore(initialList = listOf(aSessionData(sessionId = A_SESSION_ID.value))),
        clock = clock,
    )

    private fun nextAlarm() = shadowOf(context.getSystemService<AlarmManager>()).scheduledAlarms.singleOrNull()?.triggerAtMs

    @Test
    fun `each reminder is shown once at its time, and the alarm is for the next`() = runTest {
        val soon = NOW + 1.hours.inWholeMilliseconds
        val client = client(FakeAccountDataStore(mutableMapOf(reminders("\$due" to NOW - 1, "\$soon" to soon, "\$old" to NOW - 8.days.inWholeMilliseconds))))
        val alarms = alarms(client)
        alarms.follow(client)
        runCurrent()
        coVerify(exactly = 1) { notifications.show(A_SESSION_ID, match { it.eventId == EventId("\$due") }, client) }
        coVerify(exactly = 1) { notifications.show(any(), any(), any()) }
        assertThat(nextAlarm()).isEqualTo(soon)
        clock.epochMillisResult = soon
        alarms.check()
        alarms.check()
        coVerify(exactly = 2) { notifications.show(any(), any(), any()) }
        assertThat(nextAlarm()).isNull()
    }

    @Test
    fun `one that is done or put off takes its notification along`() = runTest {
        val data = FakeAccountDataStore(mutableMapOf(reminders("\$a" to NOW - 1, "\$b" to NOW - 1)))
        val client = client(data)
        val alarms = alarms(client)
        alarms.follow(client)
        runCurrent()
        data.sync("app.telemat.reminders", reminders("\$b" to NOW - 1).second)
        runCurrent()
        verify { notifications.hide(EventId("\$a")) }
        alarms.later(A_SESSION_ID, RoomId("!a:s"), EventId("\$b"))
        runCurrent()
        verify { notifications.hide(EventId("\$b")) }
        assertThat(nextAlarm()).isEqualTo(NOW + 1.hours.inWholeMilliseconds)
    }
}
