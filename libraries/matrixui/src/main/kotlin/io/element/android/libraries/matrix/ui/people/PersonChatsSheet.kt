/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId

/** One of the chats with a person, on one of their messengers. */
@Immutable
data class PersonChat(
    val roomId: RoomId,
    /** The messenger's name, or null for Matrix. */
    val network: String?,
    val name: String?,
    val time: String?,
    /** The last message, or who's typing. */
    val preview: String?,
    val isTyping: Boolean = false,
    val unread: Unread? = null,
) {
    /** What's unread, as a dot without a [count]. */
    data class Unread(val count: Long?, val isHighlighted: Boolean)
}

/** Which of the chats with a person to open: each messenger, with its last message and what's unread. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonChatsSheet(
    name: String,
    chats: List<PersonChat>,
    onPick: (RoomId) -> Unit,
    onDismiss: () -> Unit,
    current: RoomId? = null,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, scrollable = true) {
        Text(
            text = name,
            style = ElementTheme.typography.fontBodyLgMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        val titles = chats.map { it.network?.removePrefix("Facebook ") ?: "Matrix" }
        chats.forEachIndexed { index, chat ->
            // Two chats on one messenger, e.g. with an old number and a new one, are told apart by their names.
            val title = titles[index].takeIf { title -> titles.count { it == title } == 1 }
                ?: listOfNotNull(titles[index], chat.name).joinToString(" · ")
            ChatLine(chat = chat, title = title, isCurrent = chat.roomId == current, onClick = { onPick(chat.roomId) })
        }
    }
}

@Composable
private fun ChatLine(chat: PersonChat, title: String, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MessengerBadge(name = chat.network, size = 32.dp)
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = title,
                    style = ElementTheme.typography.fontBodyLgMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = chat.time.orEmpty(),
                    style = ElementTheme.typography.fontBodySmMedium,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = chat.preview ?: "No messages yet",
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = if (chat.isTyping) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    isCurrent -> Icon(
                        imageVector = CompoundIcons.Check(),
                        contentDescription = "Open now",
                        tint = ElementTheme.colors.iconAccentPrimary,
                    )
                    chat.unread != null -> UnreadIndicatorAtom(
                        count = chat.unread.count,
                        color = if (chat.unread.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                    )
                }
            }
        }
    }
}
