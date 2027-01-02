/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.element.android.features.home.impl.model.RoomListRoomSummary

private const val KEY = "rooms"

/** The people whose chats are all listed on this device, rather than the newest only, by those chats. */
internal class UnfoldedPeople private constructor(context: Context) {
    private val preferences = context.getSharedPreferences("telemat_unfolded_people", Context.MODE_PRIVATE)
    private var ids by mutableStateOf(preferences.getStringSet(KEY, null).orEmpty().toSet())

    operator fun contains(person: RoomListRoomSummary): Boolean = person.personChats.any { it.roomId.value in ids }

    fun toggle(person: RoomListRoomSummary) {
        val own = person.personChats.map { it.roomId.value }.toSet()
        ids = if (person in this) ids - own else ids + own
        preferences.edit { putStringSet(KEY, ids) }
    }

    companion object {
        private var instance: UnfoldedPeople? = null

        fun of(context: Context): UnfoldedPeople = instance ?: UnfoldedPeople(context.applicationContext).also { instance = it }
    }
}
