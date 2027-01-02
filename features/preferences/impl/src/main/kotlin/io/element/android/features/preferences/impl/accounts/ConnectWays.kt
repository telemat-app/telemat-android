/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

/** A way to sign in to a messenger, as people are offered it: [id] is the bridge's login flow. */
data class ConnectWay(val id: String, val title: String, val detail: String)

/** @param main offered at once; [other] are behind "Other ways", for when those don't work. */
data class ConnectWays(val main: List<ConnectWay>, val other: List<ConnectWay>)

private class KnownWay(val title: String, val detail: String, val isOther: Boolean = false)

private const val SECOND_SCREEN = "For when the messenger is on another phone than Telemat"

/**
 * By bridge, then by login flow, in the order offered. The same as the web's connectWays.ts, except that here the
 * messenger is most likely on the same phone, which can't scan its own screen, and that signing in on the messenger's website is
 * easy, in a browser inside the app.
 */
private val KNOWN: Map<String, Map<String, KnownWay>> = mapOf(
    "telegram" to mapOf(
        "phone" to KnownWay("Use your phone number", "Telegram sends you a code, on this phone too"),
        "qr" to KnownWay("Scan a code", SECOND_SCREEN, isOther = true),
    ),
    "whatsapp" to mapOf(
        "phone" to KnownWay("Use your phone number", "Then you confirm in WhatsApp, on this phone too"),
        "qr" to KnownWay("Scan a code", SECOND_SCREEN, isOther = true),
    ),
    "signal" to mapOf(
        "qr" to KnownWay("Scan a code", "Needs a second screen: open telemat.app on a computer and scan it there"),
    ),
    "instagram" to mapOf(
        "instagram" to KnownWay("Sign in at instagram.com", "Telemat goes on by itself once you're in"),
        "android" to KnownWay("Username and password", "If the first way doesn't work", isOther = true),
        "instagram-password" to KnownWay("Username and password, like on the website", "If the others don't work", isOther = true),
    ),
    "messenger" to mapOf(
        "facebook" to KnownWay("Sign in at facebook.com", "Telemat goes on by itself once you're in"),
        "messenger-lite" to KnownWay("Email or phone, and password", "If the first way doesn't work", isOther = true),
        "messenger-lite-android" to KnownWay("Email or phone, and password, another way", "If the others don't work", isOther = true),
        "messenger" to KnownWay("Sign in at messenger.com", "If the others don't work", isOther = true),
    ),
)

/** Never offered: for bots and for those who have a session's keys at hand. */
private val HIDDEN = setOf("bot", "manual")

fun connectWays(bridge: String, flows: List<BridgeLoginFlow>): ConnectWays {
    val known = KNOWN[bridge].orEmpty()
    val offered = flows.map { it.id }.toSet()
    val (other, main) = known.filterKeys { it in offered }.entries
        .partition { it.value.isOther }
        .let { (other, main) -> other.map { it.toWay() } to main.map { it.toWay() } }
    // What a newer bridge adds is in its own words.
    val added = flows
        .filter { it.id !in known && it.id !in HIDDEN }
        .map { ConnectWay(it.id, it.name.ifEmpty { it.id }, it.description) }
    return if (main.isNotEmpty()) ConnectWays(main, other + added) else ConnectWays(other + added, emptyList())
}

private fun Map.Entry<String, KnownWay>.toWay() = ConnectWay(key, value.title, value.detail)

/** Who runs the server the bridges are on, and could read what goes through them, as the server says it. */
data class ServerInfo(val owner: String? = null, val privacyUrl: String? = null)

data class ConnectFact(val title: String, val detail: String)

/**
 * The ways to sign in to a messenger whose bridge will run on this phone, before it does and can say so itself.
 */
fun connectWaysOnPhone(network: String): ConnectWays =
    connectWays(network, KNOWN[network].orEmpty().keys.map { BridgeLoginFlow(it, "", "") })

/** Messengers whose chats are end-to-end encrypted, which their copies on the server aren't. */
private val ENCRYPTED = setOf("whatsapp", "signal")

/**
 * What connecting a messenger means for one's chats, said before one does it: where they are, who could read them, the
 * way back. The same words as the web's connectFacts().
 */
fun connectFacts(bridge: String, name: String, owner: String?): List<ConnectFact> {
    val encryption = if (bridge in ENCRYPTED) {
        "$name encrypts them end to end, but the copies here aren't"
    } else {
        "The copies here aren't end-to-end encrypted"
    }
    return listOf(
        ConnectFact(
            title = "Your $name chats are copied here",
            detail = "Messages and files are kept on this server, so you have them on all your devices. $name's own app keeps working.",
        ),
        ConnectFact(
            title = "${owner ?: "Whoever runs this server"} could read them",
            detail = "$encryption: ${owner?.let { "$it, who runs this server," } ?: "whoever runs this server"} has the technical means to. " +
                "Other people on it can't.",
        ),
        ConnectFact(
            title = "You can disconnect at any time",
            detail = "Until then the server stays signed in for you; it doesn't keep your password. $name doesn't officially support this, " +
                "and may sign you out or limit your account.",
        ),
    )
}

/** The same as [connectFacts], for a bridge on this phone. */
fun connectFactsOnPhone(name: String, owner: String?, isOnOtherDevice: Boolean, isBackedUp: Boolean): List<ConnectFact> = listOf(
    ConnectFact(
        title = "$name is connected on this phone",
        detail = "You sign in from here, and the server never gets access to your $name account. $name's own app keeps working.",
    ),
    ConnectFact(
        title = "Nobody else can read your messages",
        detail = "They go to your other devices end-to-end encrypted. ${owner ?: "Whoever runs the server"} could see the names of people " +
            "and groups and when there's a message, but not what's in it.",
    ),
    ConnectFact(
        title = "This phone has to be on and online",
        detail = "Else new messages wait until it is. On a new phone, connect $name again and go on with the same chats. $name doesn't officially support this, " +
            "and may sign you out or limit your account.",
    ),
) + listOfNotNull(
    ConnectFact(
        title = "You had $name on another phone",
        detail = "Connecting it here ends it there. " +
            if (isBackedUp) "The same chats go on here." else "The chats from there stay, and come in once more from here.",
    ).takeIf { isOnOtherDevice }
)
