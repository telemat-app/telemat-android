/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import dev.zacsweers.metro.Inject
import io.element.android.appconfig.NotificationConfig
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.telemat.isOneToOne
import io.element.android.libraries.matrix.api.telemat.messageExcerpt
import io.element.android.libraries.push.impl.notifications.NotificationDisplayer
import io.element.android.libraries.push.impl.notifications.channels.NotificationChannels
import io.element.android.libraries.push.impl.notifications.factories.PendingIntentFactory
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val NOTIFICATION_ID = 890

/** The notifications that a reminder's time has come. */
@Inject
class ReminderNotifications(
    @ApplicationContext private val context: Context,
    private val displayer: NotificationDisplayer,
    private val channels: NotificationChannels,
    private val pendingIntentFactory: PendingIntentFactory,
    private val digestStore: DigestStore,
) {
    /** @param client null when it can't be opened now, so what the message says isn't known. */
    suspend fun show(sessionId: SessionId, reminder: TimedReminder, client: MatrixClient?) {
        if (reminder.isDigest) return showDigest(sessionId, reminder, client)
        if (reminder.isBirthday) return showBirthday(sessionId, reminder, client)
        val room = client?.getRoom(reminder.roomId)
        val info = room?.info()
        room?.close()
        val message = withTimeoutOrNull(5.seconds) { client?.messageExcerpt(reminder.roomId, reminder.eventId) }
        val text = when {
            message == null -> "A message you wanted to come back to"
            info?.isOneToOne == true -> message.text
            else -> "${message.senderName}: ${message.text}"
        }
        val notification = NotificationCompat.Builder(context, channels.getChannelIdForMessage(sessionId, noisy = true))
            .setSmallIcon(CommonDrawables.ic_notification)
            .setColor(NotificationConfig.NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(info?.name?.let { "Reminder: $it" } ?: "Reminder")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setWhen(reminder.at)
            .setAutoCancel(true)
            .setContentIntent(pendingIntentFactory.createOpenRoomPendingIntent(sessionId, reminder.roomId, reminder.eventId))
            .addAction(0, "Done", action(ReminderReceiver.ACTION_DONE, sessionId, reminder))
            .addAction(0, "In 1 hour", action(ReminderReceiver.ACTION_LATER, sessionId, reminder))
            .build()
        displayer.showNotification(tag(reminder.eventId), NOTIFICATION_ID, notification)
    }

    private suspend fun showBirthday(sessionId: SessionId, reminder: TimedReminder, client: MatrixClient?) {
        val name = client?.getRoom(reminder.roomId)?.use { it.info().name }
        val title = when {
            reminder.isBirthdayTomorrow -> if (name == null) "A birthday tomorrow" else "Tomorrow is $name's birthday"
            else -> if (name == null) "🎂 A birthday today" else "🎂 Today is $name's birthday"
        }
        val notification = NotificationCompat.Builder(context, channels.getChannelIdForMessage(sessionId, noisy = true))
            .setSmallIcon(CommonDrawables.ic_notification)
            .setColor(NotificationConfig.NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(title)
            .setContentText(if (reminder.isBirthdayTomorrow) "Open the chat" else "Write something nice")
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setWhen(reminder.at)
            .setAutoCancel(true)
            .setContentIntent(pendingIntentFactory.createOpenRoomPendingIntent(sessionId, reminder.roomId, null))
            .build()
        displayer.showNotification(tag(reminder.eventId), NOTIFICATION_ID, notification)
    }

    /** One notification for the groups with messages that waited, unless they were read meanwhile. */
    private suspend fun showDigest(sessionId: SessionId, reminder: TimedReminder, client: MatrixClient?) {
        val held = digestStore.take(sessionId)
            .filter { group -> client?.getRoom(group.roomId)?.use { it.info().run { numUnreadMessages > 0 || numUnreadNotifications > 0 } } != false }
            .sortedByDescending { it.count }
        if (held.isEmpty()) return
        val names = held.joinToString { it.name }
        val style = NotificationCompat.InboxStyle()
        held.take(6).forEach { style.addLine("${it.name}: ${it.count}") }
        val notification = NotificationCompat.Builder(context, channels.getChannelIdForMessage(sessionId, noisy = true))
            .setSmallIcon(CommonDrawables.ic_notification)
            .setColor(NotificationConfig.NOTIFICATION_ACCENT_COLOR)
            .setContentTitle(digestTitle(held))
            .setContentText(names)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setWhen(reminder.at)
            .setAutoCancel(true)
            .setContentIntent(
                held.singleOrNull()
                    ?.let { pendingIntentFactory.createOpenRoomPendingIntent(sessionId, it.roomId, null) }
                    ?: pendingIntentFactory.createOpenSessionPendingIntent(sessionId)
            )
            .build()
        displayer.showNotification(tag(reminder.eventId), NOTIFICATION_ID, notification)
    }

    fun hide(eventId: EventId) = displayer.cancelNotification(tag(eventId), NOTIFICATION_ID)

    private fun tag(eventId: EventId) = "reminder|${eventId.value}"

    private fun action(name: String, sessionId: SessionId, reminder: TimedReminder): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .setAction(name)
            // Tells the intents of the reminders apart.
            .setData("telemat-reminder:${reminder.eventId.value}".toUri())
            .putExtra(ReminderReceiver.EXTRA_SESSION_ID, sessionId.value)
            .putExtra(ReminderReceiver.EXTRA_ROOM_ID, reminder.roomId.value)
            .putExtra(ReminderReceiver.EXTRA_EVENT_ID, reminder.eventId.value)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
