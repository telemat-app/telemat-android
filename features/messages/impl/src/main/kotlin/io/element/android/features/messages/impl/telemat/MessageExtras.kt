/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.captionOrNull
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.telemat.Reminder
import io.element.android.libraries.matrix.ui.reminders.describe

/** The text of a message, or its caption. */
internal fun TimelineItemEventContent.writtenText(): String? = when (this) {
    is TimelineItemNoticeContent -> plainText.takeIf { call == null && notBridged == null }
    is TimelineItemTextBasedContent -> plainText
    else -> captionOrNull()
}?.trim()?.takeIf { it.isNotEmpty() }

/** What a message has under it. */
@Immutable
internal data class MessageExtras(
    val canUndo: Boolean,
    val failure: DeliveryFailure?,
    val isRetrying: Boolean,
    val translation: Translation?,
    val reminder: Reminder?,
) {
    val isEmpty = !canUndo && failure == null && translation == null && reminder == null
}

@Composable
internal fun messageExtras(chat: TelematChat, event: TimelineItem.Event): MessageExtras {
    val held by chat.undoSend.held.collectAsState()
    val retrying by chat.delivery.retrying.collectAsState()
    val translations by chat.assistant.translations.collectAsState()
    val reminders by chat.reminders.state.collectAsState()
    return MessageExtras(
        canUndo = held != null && event.transactionId == held && !event.isRemote,
        failure = event.deliveryFailure,
        isRetrying = event.eventId in retrying,
        translation = translations[event.eventId]?.takeIf { it.source == event.content.writtenText() },
        reminder = reminders.of(event.eventId),
    )
}

@Composable
internal fun MessageExtrasView(chat: TelematChat, event: TimelineItem.Event, extras: MessageExtras, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.widthIn(max = 320.dp),
        horizontalAlignment = if (event.isMine) Alignment.End else Alignment.Start,
    ) {
        if (extras.canUndo) {
            Label(text = "Undo", color = ElementTheme.colors.textActionAccent, onClick = chat.undoSend::undo)
        }
        extras.failure?.let { failure ->
            val what = if (failure.isCertain) "Not sent to ${failure.network}" else "May not have reached ${failure.network}"
            val text = when {
                extras.isRetrying -> "Sending…"
                failure.canRetry -> "$what · ${if (failure.isCertain) "Try again" else "Send again"}"
                else -> "$what: ${failure.reason}"
            }
            Label(
                text = text,
                color = ElementTheme.colors.textCriticalPrimary,
                icon = CompoundIcons.ErrorSolid(),
                onClick = if (failure.canRetry && !extras.isRetrying) ({ chat.delivery.retry(event) }) else null,
            )
        }
        val eventId = event.eventId ?: return@Column
        extras.translation?.let { translation ->
            when (translation) {
                is Translation.Loading -> Label(text = "Translating…", color = ElementTheme.colors.textSecondary)
                is Translation.Failed -> Label(
                    text = "The translation didn't work. · Try again",
                    color = ElementTheme.colors.textSecondary,
                    onClick = { chat.assistant.translate(eventId, translation.source) },
                )
                is Translation.Done -> {
                    Text(
                        text = translation.text,
                        style = ElementTheme.typography.fontBodyLgRegular,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                    Label(
                        text = "Hide translation",
                        color = ElementTheme.colors.textSecondary,
                        onClick = { chat.assistant.hideTranslation(eventId) },
                    )
                }
            }
        }
        extras.reminder?.let { reminder ->
            Label(
                text = reminder.describe(LocalContext.current),
                color = ElementTheme.colors.textSecondary,
                icon = if (reminder.at == null) CompoundIcons.Reply() else CompoundIcons.Time(),
                onClick = { chat.reminders.pick(eventId) },
            )
        }
    }
}

@Composable
private fun Label(text: String, color: Color, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text(text = text, style = ElementTheme.typography.fontBodySmMedium, color = color)
    }
}
