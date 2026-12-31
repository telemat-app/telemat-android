/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/** For the reminders' alarm, the buttons of their notifications, and the phone's start, which drops the alarm. */
class ReminderReceiver : BroadcastReceiver() {
    @Inject lateinit var alarms: DefaultReminderAlarms
    @AppCoroutineScope @Inject lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        context.bindings<ReminderReceiverBindings>().inject(this)
        val pending = goAsync()
        scope.launch {
            try {
                // The system doesn't wait for longer.
                withTimeoutOrNull(25.seconds) {
                    runCatchingExceptions { handle(intent) }.onFailure { Timber.w(it, "Failed to handle ${intent.action}") }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(intent: Intent) {
        val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)?.let(::SessionId)
        val roomId = intent.getStringExtra(EXTRA_ROOM_ID)?.let(::RoomId)
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID)?.let(::EventId)
        when (intent.action) {
            ACTION_DONE -> if (sessionId != null && eventId != null) alarms.done(sessionId, eventId)
            ACTION_LATER -> if (sessionId != null && roomId != null && eventId != null) alarms.later(sessionId, roomId, eventId)
            else -> alarms.check()
        }
    }

    companion object {
        const val ACTION_ALARM = "app.telemat.reminder.ALARM"
        const val ACTION_DONE = "app.telemat.reminder.DONE"
        const val ACTION_LATER = "app.telemat.reminder.LATER"
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_ROOM_ID = "room_id"
        const val EXTRA_EVENT_ID = "event_id"
    }
}

@ContributesTo(AppScope::class)
interface ReminderReceiverBindings {
    fun inject(receiver: ReminderReceiver)
}
