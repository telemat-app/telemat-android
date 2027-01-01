/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.Birthday
import io.element.android.libraries.matrix.api.telemat.birthdayOf
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.ui.birthdays.BirthdaySheet
import io.element.android.libraries.matrix.ui.birthdays.ComingBirthday
import io.element.android.libraries.matrix.ui.wallpaper.rememberToday
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The birthday of the person the chat is with. */
@SingleIn(RoomScope::class)
@Inject
class ChatBirthday(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    private val settings = client.telemat.settings
    private val chats get() = listOf(room.roomId) + (client.telemat.people.chatsOf(room.roomId) - room.roomId)

    /** Groups have none. */
    val isPossible: Boolean get() = room.info().isOneToOne
    val isPicking = MutableStateFlow(false)

    @Composable
    fun isToday(): Boolean {
        val values by settings.flow.collectAsState()
        return values.birthdayOf(chats)?.isOn(rememberToday()) == true
    }

    private fun save(birthday: Birthday?, before: Birthday?, isUndo: Boolean = false) {
        client.sessionCoroutineScope.launch {
            settings.setBirthday(chats, birthday)
                .onSuccess {
                    if (!isUndo) {
                        val done = if (birthday == null) "Birthday removed" else "You'll be reminded of it"
                        snackbarDispatcher.post(SnackbarMessage(done) { save(before, before, isUndo = true) })
                    }
                }
                .onFailure { snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?")) }
        }
    }

    @Composable
    fun Picker() {
        val isShown by isPicking.collectAsState()
        if (!isShown) return
        val values by settings.flow.collectAsState()
        val current = values.birthdayOf(chats)
        val coming by produceState(emptyList<ComingBirthday>(), values.birthdays) {
            value = values.birthdays.filterKeys { it !in chats }.mapNotNull { (roomId, birthday) ->
                client.getRoom(roomId)?.use { it.info().name }?.let { ComingBirthday(it, birthday) }
            }
        }
        BirthdaySheet(
            name = room.info().name.orEmpty(),
            current = current,
            coming = coming,
            isDayBefore = values.birthdayDayBefore,
            onDayBeforeChange = { client.sessionCoroutineScope.launch { settings.setBirthdayDayBefore(it) } },
            onSave = {
                isPicking.value = false
                save(it, before = current)
            },
            onDismiss = { isPicking.value = false },
        )
    }
}
