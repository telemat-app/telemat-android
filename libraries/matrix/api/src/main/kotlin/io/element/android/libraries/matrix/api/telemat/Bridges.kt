/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.UserId

/** The bridges and their messengers' names. */
val NETWORKS = listOf(
    "telegram" to "Telegram",
    "whatsapp" to "WhatsApp",
    "instagram" to "Instagram",
    "messenger" to "FB Messenger",
    "signal" to "Signal",
)

// The bridges' bots, which create the rooms of the chats they bridge, e.g. @whatsappbot:server.
private val BRIDGE_BOT = Regex("^@(telegram|whatsapp|signal|instagram|messenger)bot:")

/** A bridge and its messenger's name, e.g. "whatsapp" to "WhatsApp", when it's its bot. */
fun UserId.asBridgeBot(): Pair<String, String>? {
    val bridge = BRIDGE_BOT.find(value)?.groupValues?.get(1) ?: return null
    return NETWORKS.firstOrNull { it.first == bridge }
}

/** The bridge of a chat and its messenger's name, from the bot that created it; null for a Matrix chat. */
fun bridgeOf(creators: List<UserId>): Pair<String, String>? = creators.firstNotNullOfOrNull { it.asBridgeBot() }
