/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.startchat.impl.root

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.createroom.CreateRoomParameters
import io.element.android.libraries.matrix.api.createroom.RoomPreset
import io.element.android.libraries.matrix.api.roomdirectory.RoomVisibility
import org.json.JSONObject

/** Which chat is the user's saved messages: in the account data, so the web opens the same one. */
private const val ACCOUNT_DATA_TYPE = "org.interferolog.saved_messages"

internal const val SAVED_MESSAGES_NAME = "Saved messages"

/** "Saved messages", like Telegram's: a chat with only the user, for notes and things to keep. Made the first time. */
internal suspend fun MatrixClient.openSavedMessages(): Result<RoomId> = runCatching {
    val saved = getAccountData(ACCOUNT_DATA_TYPE).getOrThrow()
        ?.let { JSONObject(it).optString("room_id").takeIf { id -> id.isNotEmpty() } }
        ?.let(::RoomId)
    if (saved != null && saved in getJoinedRoomIds().getOrDefault(emptySet())) return@runCatching saved
    val roomId = createRoom(
        CreateRoomParameters(
            name = SAVED_MESSAGES_NAME,
            topic = "Notes and things to keep, for you only",
            isEncrypted = true,
            visibility = RoomVisibility.Private,
            preset = RoomPreset.PRIVATE_CHAT,
        )
    ).getOrThrow()
    setAccountData(ACCOUNT_DATA_TYPE, JSONObject().put("room_id", roomId.value).toString()).getOrThrow()
    roomId
}
