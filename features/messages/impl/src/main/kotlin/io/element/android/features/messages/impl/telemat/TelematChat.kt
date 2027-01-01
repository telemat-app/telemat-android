/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.runtime.staticCompositionLocalOf
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope

/** What Telemat adds to an open chat. */
@SingleIn(RoomScope::class)
@Inject
class TelematChat(
    val reminders: MessageReminders,
    val undoSend: SendUndo,
    val assistant: Assistant,
    val delivery: DeliveryRetry,
    val person: PersonChats,
    val quickReplies: QuickReplies,
    val deletedMessages: DeletedMessages,
    val wallpaper: ChatWallpaper,
    val birthday: ChatBirthday,
    val name: ChatName,
)

/** Null in previews. */
val LocalTelematChat = staticCompositionLocalOf<TelematChat?> { null }
