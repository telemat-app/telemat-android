/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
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
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId

/** How many messages of a group wait to be told of. */
data class HeldMessages(val roomId: RoomId, val name: String, val count: Int)

/** The groups with messages that wait for the time groups notify together. What they say isn't kept. */
@SingleIn(AppScope::class)
@Inject
class DigestStore(@ApplicationContext context: Context) {
    private val preferences: SharedPreferences = context.getSharedPreferences("telemat_digest", Context.MODE_PRIVATE)

    @Synchronized
    fun add(sessionId: SessionId, roomId: RoomId, name: String) {
        val held = all(sessionId)
        val count = held.find { it.roomId == roomId }?.count ?: 0
        set(sessionId, held.filterNot { it.roomId == roomId } + HeldMessages(roomId, name, count + 1))
    }

    /** Gives them, and forgets them. */
    @Synchronized
    fun take(sessionId: SessionId): List<HeldMessages> = all(sessionId).also { preferences.edit { remove(sessionId.value) } }

    private fun all(sessionId: SessionId) = preferences.getStringSet(sessionId.value, null).orEmpty().mapNotNull { line ->
        val (roomId, count, name) = line.split(" ", limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
        HeldMessages(RoomId(roomId), name, count.toIntOrNull() ?: return@mapNotNull null)
    }

    private fun set(sessionId: SessionId, held: List<HeldMessages>) = preferences.edit {
        putStringSet(sessionId.value, held.map { "${it.roomId.value} ${it.count} ${it.name}" }.toSet())
    }
}
