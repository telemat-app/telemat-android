/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.ui.scheduled.EditScheduledMessageDialog
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import kotlinx.collections.immutable.ImmutableList

/** The room's scheduled messages, above the composer: how many, and each one to send now or cancel. */
@Composable
internal fun ScheduledMessagesBar(
    messages: ImmutableList<ScheduledMessage>,
    onSendNow: (String) -> Unit,
    onCancel: (String) -> Unit,
    onEdit: (delayId: String, body: String, sendAtMillis: Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (messages.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ScheduledMessage?>(null) }
    editing?.let { message ->
        EditScheduledMessageDialog(
            message = message,
            onSave = { body, sendAt ->
                editing = null
                onEdit(message.delayId, body, sendAt)
            },
            onDismiss = { editing = null },
        )
    }
    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .border(1.dp, ElementTheme.colors.borderInteractiveSecondary, RoundedCornerShape(12.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CompoundIcons.Time(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.size(16.dp),
            )
            val count = if (messages.size == 1) "1 scheduled message" else "${messages.size} scheduled messages"
            Text(
                text = "$count · next ${formatSendAt(messages.first().sendAtMillis)}",
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            )
            Text(
                text = if (expanded) "Hide" else "Show",
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textActionAccent,
            )
        }
        if (expanded) {
            messages.forEach { message ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = formatSendAt(message.sendAtMillis),
                            style = ElementTheme.typography.fontBodyXsRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                        Text(
                            text = message.body ?: "Encrypted message",
                            style = ElementTheme.typography.fontBodySmRegular,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (message.body != null) TextButton(text = "Edit", onClick = { editing = message })
                    TextButton(text = "Send now", onClick = { onSendNow(message.delayId) })
                    TextButton(text = "Cancel", destructive = true, onClick = { onCancel(message.delayId) })
                }
            }
        }
    }
}
