/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemReadReceipts
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.matrix.api.timeline.item.event.LocalEventSendState
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList

/**
 * Who has read how far in the chat, for the ticks in one's own messages, which take the place of the line of avatars under
 * messages: each of those was as high as a message.
 *
 * @param events the messages somebody has read up to, the newest first.
 */
@Immutable
class ReadMarks private constructor(private val events: List<TimelineItem.Event>) {
    /** Whether anybody has read a message: that one, or a later one. */
    fun isRead(event: TimelineItem.Event): Boolean = events.firstOrNull()?.let { it.sentTimeMillis >= event.sentTimeMillis } == true

    /** The message with everybody who has read it. */
    fun withReaders(event: TimelineItem.Event): TimelineItem.Event {
        val readers = events.takeWhile { it.sentTimeMillis >= event.sentTimeMillis }
            .flatMap { it.readReceiptState.receipts }
            .distinctBy { it.userId }
        return event.copy(readReceiptState = TimelineItemReadReceipts(readers.toImmutableList()))
    }

    companion object {
        val NONE = ReadMarks(emptyList())

        fun of(items: List<TimelineItem>): ReadMarks {
            val events = items.flatMap { item ->
                when (item) {
                    is TimelineItem.Event -> listOf(item)
                    is TimelineItem.GroupedEvents -> item.events
                    is TimelineItem.Virtual -> emptyList()
                }
            }
            return ReadMarks(events.filter { it.readReceiptState.receipts.isNotEmpty() }.sortedByDescending { it.sentTimeMillis })
        }
    }
}

val LocalReadMarks = compositionLocalOf { ReadMarks.NONE }

/** How one's own message is doing, after its time: a clock while it's being sent, a tick once sent, two once read. */
@Composable
internal fun MessageTicks(
    event: TimelineItem.Event,
    onShowReaders: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val sendState = event.pendingSend()?.second
    // Said elsewhere: in red by the time, or under the message.
    if (!event.isMine || event.failedToSend || event.deliveryFailure != null) return
    if (sendState is LocalEventSendState.Sending) {
        Icon(
            imageVector = CompoundIcons.Time(),
            contentDescription = stringResource(CommonStrings.common_sending),
            tint = ElementTheme.colors.iconSecondary,
            modifier = modifier.size(13.dp),
        )
        return
    }
    val isRead = LocalReadMarks.current.isRead(event)
    val color = if (isRead) ElementTheme.colors.iconAccentPrimary else ElementTheme.colors.iconSecondary
    val description = if (isRead) "Read" else stringResource(CommonStrings.common_sent)
    Canvas(
        modifier = modifier
            .then(
                if (isRead && onShowReaders != null) {
                    Modifier.testTag(TestTags.messageReadReceipts).clickable(onClick = onShowReaders).padding(vertical = 3.dp)
                } else {
                    Modifier
                }
            )
            .size(width = if (isRead) 16.dp else 11.dp, height = 11.dp)
            .semantics { contentDescription = description }
    ) {
        val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun tick(left: Float, isCut: Boolean) {
            val path = Path().apply {
                // The second of two starts where the first one crosses it.
                if (isCut) moveTo(left + 3.6.dp.toPx(), 7.9.dp.toPx()) else moveTo(left + 1.dp.toPx(), 6.dp.toPx())
                lineTo(left + 4.2.dp.toPx(), if (isCut) 8.6.dp.toPx() else 9.dp.toPx())
                lineTo(left + 10.dp.toPx(), 2.2.dp.toPx())
            }
            drawPath(path, color, style = stroke)
        }
        tick(0f, isCut = false)
        if (isRead) tick(5.dp.toPx(), isCut = true)
    }
}
