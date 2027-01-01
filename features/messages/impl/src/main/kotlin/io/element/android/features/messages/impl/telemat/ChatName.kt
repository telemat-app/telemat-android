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
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.ui.names.ChatNameSheet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The user's own name for the chat. */
@SingleIn(RoomScope::class)
@Inject
class ChatName(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    val isPicking = MutableStateFlow(false)

    @Composable
    fun Picker() {
        val isShown by isPicking.collectAsState()
        if (!isShown) return
        val chats = client.telemat.people.chatsOf(room.roomId)
        val values by client.telemat.settings.flow.collectAsState()
        ChatNameSheet(
            name = room.info().name.orEmpty(),
            isOwn = chats.any { it in values.chatNames },
            isPerson = room.info().isOneToOne,
            onSave = { name ->
                isPicking.value = false
                client.sessionCoroutineScope.launch {
                    client.telemat.settings.setChatName(chats, name)
                        .onSuccess { undo ->
                            val done = if (name == null) "It has its name again" else "It's “$name” now"
                            snackbarDispatcher.post(SnackbarMessage(done) { client.sessionCoroutineScope.launch { undo() } })
                        }
                        .onFailure { snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?")) }
                }
            },
            onDismiss = { isPicking.value = false },
        )
    }
}
