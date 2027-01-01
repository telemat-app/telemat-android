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
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.Birthday
import io.element.android.libraries.matrix.api.telemat.birthdayOf
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.ui.birthdays.BirthdaySheet
import io.element.android.libraries.matrix.ui.birthdays.ComingBirthday
import io.element.android.libraries.matrix.ui.birthdays.TelegramBirthdays
import io.element.android.libraries.matrix.ui.wallpaper.rememberToday
import io.element.android.libraries.network.HomeserverApi
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber

/** The birthday of the person the chat is with. */
@SingleIn(RoomScope::class)
@Inject
class ChatBirthday(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val api: HomeserverApi,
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

    private val telegramText = MutableStateFlow<String?>(null)
    private val isFilling = MutableStateFlow(false)

    /** Adds those people show on Telegram; its bridge asks about one person at a time, so the first time it takes a while. */
    private fun fillFromTelegram() {
        if (!isFilling.compareAndSet(expect = false, update = true)) return
        client.sessionCoroutineScope.launch {
            runCatchingExceptions {
                var added = 0
                while (true) {
                    val answer = api.get(
                        sessionId = client.sessionId,
                        path = "/_synapse/client/telemat/bridge",
                        query = mapOf("bridge" to "telegram", "path" to "/v3/seva/birthdays"),
                    )
                    added += settings.addBirthdays(answer.birthdays(), client.telemat.people::chatsOf).getOrThrow()
                    if (answer.optBoolean("done")) break
                    telegramText.value = "Asking Telegram: ${answer.optInt("checked")} of ${answer.optInt("total")} people. You can close this."
                    delay(5.seconds)
                }
                telegramText.value = if (added == 0) "No new ones on Telegram" else "Added $added from Telegram"
            }.onFailure {
                Timber.w(it, "Failed to get the birthdays from Telegram")
                telegramText.value = "Telegram didn't give them. Try again later."
            }
            isFilling.value = false
        }
    }

    private suspend fun JSONObject.birthdays(): Map<RoomId, Birthday> {
        val list = optJSONArray("birthdays") ?: return emptyMap()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.getJSONObject(index)
            val roomId = RoomId(item.getString("room_id"))
            val birthday = Birthday.parse(item.getString("birthday")) ?: return@mapNotNull null
            // A chat the user left is no longer there.
            client.getRoom(roomId)?.use { roomId to birthday }
        }.toMap()
    }

    @Composable
    fun Picker() {
        val isShown by isPicking.collectAsState()
        if (!isShown) return
        val values by settings.flow.collectAsState()
        val current = values.birthdayOf(chats)
        val hasTelegram by produceState(false) {
            value = client.roomListService.allRooms.summaries.first().any { it.info.topic?.startsWith("Telegram private chat") == true }
        }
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
            telegram = TelegramBirthdays(
                text = telegramText.collectAsState().value,
                isBusy = isFilling.collectAsState().value,
                onFill = ::fillFromTelegram,
            ).takeIf { hasTelegram },
        )
    }
}
