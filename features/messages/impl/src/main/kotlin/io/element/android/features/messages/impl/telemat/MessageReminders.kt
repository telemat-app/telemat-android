/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import android.content.Context
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.RemindersState
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.ui.reminders.ReminderActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The reminders of the chat's messages. */
@SingleIn(RoomScope::class)
@Inject
class MessageReminders(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    snackbarDispatcher: SnackbarDispatcher,
    @ApplicationContext context: Context,
) {
    private val reminders = client.telemat.reminders
    private val actions = ReminderActions(client, snackbarDispatcher, context)
    val state: StateFlow<RemindersState> = reminders.state

    private val _picking = MutableStateFlow<EventId?>(null)

    /** The message whose reminder is being picked. */
    val picking: StateFlow<EventId?> = _picking.asStateFlow()

    fun pick(eventId: EventId) {
        _picking.value = eventId
    }

    fun stopPicking() {
        _picking.value = null
    }

    fun set(eventId: EventId, at: Long?) {
        stopPicking()
        actions.set(room.roomId, eventId, at)
    }

    fun remove(eventId: EventId) {
        stopPicking()
        actions.remove(eventId)
    }

    /** A message that's answered needs no reminder. */
    fun onReply(eventId: EventId) {
        client.sessionCoroutineScope.launch { reminders.onReply(eventId) }
    }

    /** A reaction can be the answer to the other person. */
    fun onReaction() {
        if (!room.info().isOneToOne) return
        client.sessionCoroutineScope.launch { reminders.onReaction(room.roomId) }
    }
}
