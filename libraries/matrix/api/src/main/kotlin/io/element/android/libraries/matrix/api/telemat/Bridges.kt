/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomInfo

/** The bridges and their messengers' names. */
val NETWORKS = listOf(
    "telegram" to "Telegram",
    "whatsapp" to "WhatsApp",
    "instagram" to "Instagram",
    "messenger" to "FB Messenger",
    "signal" to "Signal",
)

// The bridges' bots, which create the rooms of the chats they bridge, e.g. @whatsappbot:server; @own0123456789_whatsappbot:server for
// someone's own bridge, on a device of theirs.
private val BRIDGE_BOT = Regex("^@(?:own[0-9a-f]{10}_)?(telegram|whatsapp|signal|instagram|messenger)bot:")

/** How the homeserver knows the user's own bridge to a messenger, on a device of theirs. */
fun ownBridge(network: String) = "own-$network"

/** A bridge and its messenger's name, e.g. "whatsapp" to "WhatsApp", when it's its bot. */
fun UserId.asBridgeBot(): Pair<String, String>? {
    val network = BRIDGE_BOT.find(value)?.groupValues?.get(1) ?: return null
    val (_, name) = NETWORKS.firstOrNull { it.first == network } ?: return null
    return (if (value.startsWith("@own")) ownBridge(network) else network) to name
}

/** The bridge of a chat and its messenger's name, from the bot that created it; null for a Matrix chat. */
fun bridgeOf(creators: List<UserId>): Pair<String, String>? = creators.firstNotNullOfOrNull { it.asBridgeBot() }

/** Whether the chat is on another messenger, through a bridge. */
val RoomInfo.isBridged: Boolean get() = bridgeOf(creators) != null

/** Whether it's a bridge's own user, which makes the chats and isn't anybody in them. */
val UserId.isBridgeBot: Boolean get() = BRIDGE_BOT.containsMatchIn(value)

// Who bridges make for people, e.g. @telegram_123:example.org.
private val BRIDGED_ID = Regex("^@(?:own[0-9a-f]{10}_)?(telegram|whatsapp|signal|instagram|messenger)_([^:]+):")
private val PHONE = Regex("\\d{7,15}")

/**
 * The address as it's shown to people. Those that bridges make say nothing to anyone: their messenger instead, with
 * the phone number where that's the ID. The same as the web's shownUserId().
 */
val UserId.shown: String
    get() {
        val (bridge, id) = BRIDGED_ID.find(value)?.destructured ?: return value
        val messenger = NETWORKS.first { it.first == bridge }.second
        return if (bridge == "whatsapp" && PHONE.matches(id)) "$messenger +$id" else messenger
    }

/** Whether the address tells someone apart from others of the same name: a messenger's name alone doesn't. */
val UserId.tellsApart: Boolean get() = shown == value || "+" in shown
