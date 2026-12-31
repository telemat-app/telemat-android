/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.roomlist.ArchivedChat
import io.element.android.features.home.impl.roomlist.ArchivedChatsSummary
import io.element.android.features.home.impl.scheduled.LaterSummary
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import kotlinx.collections.immutable.persistentListOf

/**
 * The "Archived chats" entry at the top of the room list, like in Telegram.
 * It shows the names of the most recent archived chats, unread ones in bold, and how many of them are unread.
 */
@Composable
internal fun ArchivedChatsRow(
    summary: ArchivedChatsSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Like Telegram: the names of unread chats stand out.
    val unreadColor = ElementTheme.colors.textPrimary
    ListTopRow(
        icon = CompoundIcons.ExportArchive(),
        title = stringResource(R.string.screen_roomlist_archived_chats),
        subtitle = buildAnnotatedString {
            summary.chats.forEachIndexed { index, chat ->
                if (index > 0) append(", ")
                if (chat.isUnread) {
                    withStyle(SpanStyle(color = unreadColor, fontWeight = FontWeight.SemiBold)) { append(chat.name) }
                } else {
                    append(chat.name)
                }
            }
        },
        count = summary.unreadCount,
        onClick = onClick,
        modifier = modifier,
    )
}

/** The entry for later at the top of the room list, while there is anything: what's due, or what comes next, and when. */
@Composable
internal fun LaterRow(
    summary: LaterSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDue = summary.dueNames.isNotEmpty()
    val next = listOfNotNull(summary.nextAtMillis?.let { formatSendAt(it) }, summary.nextRoomName)
    ListTopRow(
        icon = CompoundIcons.Time(),
        title = summary.title,
        subtitle = AnnotatedString(if (isDue) "Due: ${summary.dueNames.joinToString()}" else next.joinToString(": ")),
        count = summary.count,
        countColor = if (isDue) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
        onClick = onClick,
        modifier = modifier,
    )
}

@Composable
private fun ListTopRow(
    icon: ImageVector,
    title: String,
    subtitle: AnnotatedString,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier,
    // Grey, like Telegram: these should not compete for attention.
    countColor: Color = ElementTheme.colors.iconQuaternary,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = minHeight)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(AvatarSize.RoomListItem.dp)
                .background(ElementTheme.colors.bgSubtleSecondary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (count > 0) {
            UnreadIndicatorAtom(
                count = count.toLong(),
                color = countColor,
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun ArchivedChatsRowPreview() = ElementPreview {
    ArchivedChatsRow(
        summary = ArchivedChatsSummary(
            chats = persistentListOf(
                ArchivedChat(name = "Alice", isUnread = true),
                ArchivedChat(name = "Old project", isUnread = false),
                ArchivedChat(name = "News channel", isUnread = true),
            ),
            unreadCount = 3,
        ),
        onClick = {},
    )
}

@PreviewsDayNight
@Composable
internal fun LaterRowPreview() = ElementPreview {
    LaterRow(
        summary = LaterSummary(title = "Reminders and scheduled", count = 4, nextAtMillis = 0, nextRoomName = "Alice"),
        onClick = {},
    )
}
