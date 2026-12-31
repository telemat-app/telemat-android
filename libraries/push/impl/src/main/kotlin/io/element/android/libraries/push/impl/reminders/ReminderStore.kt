/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId

/** A reminder with a time, as it's kept to be there without its account. */
data class TimedReminder(val at: Long, val eventId: EventId, val roomId: RoomId) {
    /** The same message at another time is another reminder. */
    val key = "$at ${eventId.value}"
}

/** The reminders with a time of each account, and which of them this device has notified of. */
@SingleIn(AppScope::class)
@Inject
class ReminderStore(@ApplicationContext context: Context) {
    private val preferences: SharedPreferences = context.getSharedPreferences("telemat_reminders", Context.MODE_PRIVATE)

    fun sessions(): List<SessionId> = preferences.all.keys.filter { it.startsWith(TIMED) }.map { SessionId(it.removePrefix(TIMED)) }

    fun timed(sessionId: SessionId): List<TimedReminder> = preferences.getStringSet(TIMED + sessionId.value, null).orEmpty().mapNotNull { line ->
        val (at, eventId, roomId) = line.split(" ").takeIf { it.size == 3 } ?: return@mapNotNull null
        TimedReminder(at.toLongOrNull() ?: return@mapNotNull null, EventId(eventId), RoomId(roomId))
    }

    /** Those notified of since [shownSince] are remembered also when they're gone, as "Undo" brings them back. */
    fun setTimed(sessionId: SessionId, reminders: List<TimedReminder>, shownSince: Long) = preferences.edit {
        val keys = reminders.map { it.key }.toSet()
        putStringSet(TIMED + sessionId.value, reminders.map { "${it.key} ${it.roomId.value}" }.toSet())
        putStringSet(SHOWN + sessionId.value, shown(sessionId).filter { it in keys || it.substringBefore(" ").toLong() > shownSince }.toSet())
    }

    fun forget(sessionId: SessionId) = preferences.edit {
        remove(TIMED + sessionId.value)
        remove(SHOWN + sessionId.value)
    }

    /** The [TimedReminder.key]s of those notified of. */
    fun shown(sessionId: SessionId): Set<String> = preferences.getStringSet(SHOWN + sessionId.value, null).orEmpty()

    fun setShown(sessionId: SessionId, reminder: TimedReminder) = preferences.edit {
        putStringSet(SHOWN + sessionId.value, shown(sessionId) + reminder.key)
    }

    private companion object {
        const val TIMED = "timed:"
        const val SHOWN = "shown:"
    }
}
