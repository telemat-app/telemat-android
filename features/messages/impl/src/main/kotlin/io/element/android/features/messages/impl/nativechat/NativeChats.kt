/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.nativechat

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import dev.zacsweers.metro.Inject
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.room.RoomInfo
import timber.log.Timber

// The users the mautrix bridges create for the people of each network, e.g. @telegram_123456:example.org.
private val TELEGRAM_USER = Regex("^@(?:own[0-9a-f]{10}_)?telegram_(\\d+):")
private val WHATSAPP_PHONE_USER = Regex("^@whatsapp_(\\d+):")
private val WHATSAPP_USER = Regex("^@whatsapp_")
// Signal, Instagram and FB Messenger users are known by IDs their apps can't open a chat by: those open the app.
private val SIGNAL_USER = Regex("^@signal_")
private val INSTAGRAM_USER = Regex("^@instagram_")
private val MESSENGER_USER = Regex("^@(?:own[0-9a-f]{10}_)?(messenger|facebook)_")
private val BRIDGED_USER = listOf(TELEGRAM_USER, WHATSAPP_USER, SIGNAL_USER, INSTAGRAM_USER, MESSENGER_USER)

// The bridges put the number in the topic of private chats: "WhatsApp private chat · +4312345678", and the
// Telegram one the username too: "Telegram private chat · @username · +4312345678".
private val TOPIC_PHONE = Regex("· \\+(\\d+)")
private val TOPIC_USERNAME = Regex("· @(\\w+)")

/** Whether a room with these members is bridged from a messenger, which its call buttons open. */
fun isNativeChat(members: List<String>): Boolean = members.any { member -> BRIDGED_USER.any { it.containsMatchIn(member) } }

private val TELEGRAM_PACKAGES = listOf("org.telegram.messenger", "org.telegram.messenger.web")
private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
private val SIGNAL_PACKAGES = listOf("org.thoughtcrime.securesms")
private val INSTAGRAM_PACKAGES = listOf("com.instagram.android", "com.instagram.lite")
private val MESSENGER_PACKAGES = listOf("com.facebook.orca", "com.facebook.mlite")

/**
 * Opens a bridged chat in its messenger's app, e.g. a Telegram chat in Telegram: calls can't be bridged, so the
 * call buttons of a bridged chat open it there, to call from there.
 *
 * Private chats on Telegram and WhatsApp open the chat itself, other chats only the app, as there's no link to them.
 */
@Inject
class NativeChats(
    @ApplicationContext private val context: Context,
) {
    /**
     * Opens the chat of the room in its messenger's app, returns false when it isn't a bridged chat.
     *
     * @param members some of the room's members: the room's heroes aren't enough, as the server leaves them out of
     * rooms with a name, like the bridged ones.
     */
    fun open(room: RoomInfo, members: List<String>): Boolean {
        // The person a private chat is with: the only bridged user of a room with the user and the bridge's bot.
        val bridgedUsers = members.filter { TELEGRAM_USER.containsMatchIn(it) || WHATSAPP_USER.containsMatchIn(it) }
        val other = bridgedUsers.singleOrNull()?.takeIf { room.isDirect || members.size <= 3 }
        // A private chat's topic names the person it's with: the surest way, as a Telegram chat also has the bridge's
        // user for the user's own Telegram account, so it seems to have two people in it.
        val topic = room.topic.orEmpty()
        val topicUsername = TOPIC_USERNAME.find(topic)?.groupValues?.get(1)
        val topicPhone = TOPIC_PHONE.find(topic)?.groupValues?.get(1)
        val intent = when {
            topic.startsWith("Telegram private chat") && (topicUsername != null || topicPhone != null) ->
                viewIntent(if (topicUsername != null) "tg://resolve?domain=$topicUsername" else "tg://resolve?phone=$topicPhone")
            topic.startsWith("WhatsApp private chat") && topicPhone != null -> viewIntent("https://wa.me/$topicPhone")
            other != null && TELEGRAM_USER.containsMatchIn(other) -> {
                // Telegram opens a chat by username or phone number reliably, by user ID only when it has the user at hand.
                val username = room.topic?.let { TOPIC_USERNAME.find(it)?.groupValues?.get(1) }
                val phone = room.topic?.let { TOPIC_PHONE.find(it)?.groupValues?.get(1) }
                when {
                    username != null -> viewIntent("tg://resolve?domain=$username")
                    phone != null -> viewIntent("tg://resolve?phone=$phone")
                    else -> viewIntent("tg://openmessage?user_id=${TELEGRAM_USER.find(other)!!.groupValues[1]}")
                }
            }
            other != null && WHATSAPP_USER.containsMatchIn(other) -> {
                val phone = WHATSAPP_PHONE_USER.find(other)?.groupValues?.get(1)
                    ?: room.topic?.let { TOPIC_PHONE.find(it)?.groupValues?.get(1) }
                phone?.let { viewIntent("https://wa.me/$it") } ?: launchIntent(WHATSAPP_PACKAGES)
            }
            members.any { TELEGRAM_USER.containsMatchIn(it) } -> launchIntent(TELEGRAM_PACKAGES)
            members.any { WHATSAPP_USER.containsMatchIn(it) } -> launchIntent(WHATSAPP_PACKAGES)
            members.any { SIGNAL_USER.containsMatchIn(it) } -> launchIntent(SIGNAL_PACKAGES)
            members.any { INSTAGRAM_USER.containsMatchIn(it) } -> launchIntent(INSTAGRAM_PACKAGES)
            members.any { MESSENGER_USER.containsMatchIn(it) } -> launchIntent(MESSENGER_PACKAGES)
            else -> return false
        }
        if (intent == null) {
            Timber.w("No app to open the bridged chat ${room.id}")
            return false
        }
        return try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "No app to open the bridged chat ${room.id}")
            false
        }
    }

    private fun viewIntent(link: String) = Intent(Intent.ACTION_VIEW, link.toUri())

    private fun launchIntent(packages: List<String>): Intent? =
        packages.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }
}
