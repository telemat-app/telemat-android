/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.telemat.RemindersState
import io.element.android.libraries.push.api.reminders.ReminderAlarms
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

// One that came due long ago, e.g. before signing in here, only waits in the list.
private val NOTIFY_FOR = 7.days

/**
 * One alarm, for the next of the reminders of every account. The system drops alarms when it starts and when the app is
 * updated, so [ReminderReceiver] sets it again then.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = dev.zacsweers.metro.binding<ReminderAlarms>())
@dev.zacsweers.metro.Inject
class DefaultReminderAlarms(
    @ApplicationContext private val context: Context,
    private val store: ReminderStore,
    private val notifications: ReminderNotifications,
    private val matrixClientProvider: MatrixClientProvider,
    private val sessionStore: SessionStore,
    private val clock: SystemClock,
) : ReminderAlarms {
    private val followed = mutableMapOf<SessionId, MatrixClient>()
    private val updating = Mutex()

    override fun follow(client: MatrixClient) {
        synchronized(followed) {
            if (followed.put(client.sessionId, client) === client) return
        }
        client.sessionCoroutineScope.launch {
            combine(client.telemat.reminders.changes, client.telemat.settings.flow) { reminders, _ -> reminders }.collect { update(client, it) }
        }
    }

    /** The alarm's time has come, or the phone started. */
    suspend fun check() = try {
        for (sessionId in store.sessions()) checkSession(sessionId)
    } finally {
        // Also when the time for this ran out.
        schedule()
    }

    private suspend fun checkSession(sessionId: SessionId) {
        if (sessionStore.getSession(sessionId.value) == null) {
            store.forget(sessionId)
            return
        }
        if (store.unshown(sessionId).none { it.at <= clock.epochMillis() }) return
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull()
        if (client == null) {
            updating.withLock { showDue(sessionId, null) }
            return
        }
        // It may have been answered or moved on another device since.
        withTimeoutOrNull(4.seconds) { client.roomListService.state.first { it == RoomListService.State.Running } }
        update(client, client.telemat.reminders.load())
        follow(client)
    }

    suspend fun done(sessionId: SessionId, eventId: EventId) {
        notifications.hide(eventId)
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return
        client.telemat.reminders.remove(eventId)
    }

    /** Reminds once more in an hour. */
    suspend fun later(sessionId: SessionId, roomId: RoomId, eventId: EventId) {
        notifications.hide(eventId)
        val client = matrixClientProvider.getOrRestore(sessionId).getOrNull() ?: return
        client.telemat.reminders.set(roomId, eventId, clock.epochMillis() + 1.hours.inWholeMilliseconds)
        update(client, client.telemat.reminders.load())
    }

    private suspend fun update(client: MatrixClient, state: RemindersState) {
        val settings = client.telemat.settings.load()
        val timed = state.all.mapNotNull { reminder -> reminder.at?.let { TimedReminder(it, reminder.eventId, reminder.roomId) } } +
            birthdayReminders(settings, clock.epochMillis()) + digestReminders(settings, clock.epochMillis())
        updating.withLock {
            val keys = timed.map { it.key }.toSet()
            store.timed(client.sessionId).filter { it.key !in keys }.forEach { notifications.hide(it.eventId) }
            store.setTimed(client.sessionId, timed, shownSince = clock.epochMillis() - NOTIFY_FOR.inWholeMilliseconds)
            showDue(client.sessionId, client)
        }
        schedule()
    }

    private suspend fun showDue(sessionId: SessionId, client: MatrixClient?) {
        val now = clock.epochMillis()
        for (reminder in store.unshown(sessionId).filter { it.at <= now }) {
            // First, so one that fails to show isn't tried forever.
            store.setShown(sessionId, reminder)
            if (reminder.at > now - NOTIFY_FOR.inWholeMilliseconds) notifications.show(sessionId, reminder, client)
        }
    }

    private fun schedule() {
        val alarms = context.getSystemService<AlarmManager>() ?: return
        val alarm = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_ALARM),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val next = store.sessions().flatMap { store.unshown(it) }.minOfOrNull { it.at }
        if (next == null) {
            alarms.cancel(alarm)
            return
        }
        Timber.d("Next reminder at $next")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
        }
    }

    private fun ReminderStore.unshown(sessionId: SessionId): List<TimedReminder> {
        val shown = shown(sessionId)
        return timed(sessionId).filter { it.key !in shown }
    }
}
