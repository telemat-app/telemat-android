/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.timeline.JumpToUnreadState
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt

// Fewer are read as fast as their summary.
private const val WORTH_IT = 30
private const val WORTH_IT_LOADED = 15

/** Whether enough was missed to sum it up: the [items] are from the most recent one. */
internal fun isWorthCatchingUp(items: List<TimelineItem>, jumpToUnread: JumpToUnreadState): Boolean {
    fun messages(items: List<TimelineItem>) = items.count { it is TimelineItem.Event && it.content !is TimelineItemStateContent }
    return when (jumpToUnread) {
        JumpToUnreadState.Hidden -> false
        is JumpToUnreadState.InWindow -> messages(items.take(jumpToUnread.index)) >= WORTH_IT
        // There are more before the ones loaded.
        is JumpToUnreadState.OutOfWindow -> messages(items) >= WORTH_IT_LOADED
    }
}

/** Sums up what was missed, beside the button that jumps to it. */
@Composable
internal fun CatchUpPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = ElementTheme.colors.bgCanvasDefault,
        shadowElevation = 4.dp,
    ) {
        Text(
            text = "Catch me up",
            style = ElementTheme.typography.fontBodyMdMedium,
            modifier = Modifier
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CatchUpSheet(assistant: Assistant, onGoToFirstUnread: () -> Unit) {
    val current by assistant.catchUp.collectAsState()
    val catchUp = current ?: return
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = assistant::closeCatchUp,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = "Catch me up",
            style = ElementTheme.typography.fontHeadingSmMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val textModifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        when (catchUp) {
            CatchUp.Loading -> Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text("Reading what you missed…", color = ElementTheme.colors.textSecondary)
            }
            CatchUp.NoText -> Text("There's no text in what you missed, only media.", modifier = textModifier)
            CatchUp.Failed -> Row(modifier = textModifier, verticalAlignment = Alignment.CenterVertically) {
                Text("The summary didn't work.", modifier = Modifier.weight(1f))
                TextButton(text = "Try again", onClick = assistant::startCatchUp)
            }
            is CatchUp.Done -> {
                val about = when {
                    catchUp.since == null -> "The newest ${catchUp.count} messages"
                    catchUp.count == 1 -> "1 message since ${formatSendAt(context, catchUp.since)}"
                    else -> "${catchUp.count} messages since ${formatSendAt(context, catchUp.since)}"
                }
                Text(about, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary, modifier = textModifier)
                Text(catchUp.text, style = ElementTheme.typography.fontBodyLgRegular, modifier = textModifier)
                Text(
                    text = "Written by a language model on Telemat's server. It can be wrong.",
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                    modifier = textModifier,
                )
            }
        }
        if (catchUp != CatchUp.Loading) {
            Button(
                text = "Go to the first unread",
                onClick = {
                    assistant.closeCatchUp()
                    onGoToFirstUnread()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}
