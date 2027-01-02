/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.matrix.api.telemat.OwnAccount
import io.element.android.libraries.matrix.ui.calm.LocalCalm
import io.element.android.libraries.matrix.ui.people.OwnAccountBadge
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.features.home.impl.R
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.persistentListOf

/**
 * The inbox tabs above the room list, like the folder tabs in Telegram: one tap switches messenger,
 * and each tab shows how many of its chats are unread. [trailing] sits at the end of the row.
 */
@Composable
internal fun InboxTabs(
    state: InboxState,
    onSelectInbox: (Inbox) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 8.dp),
        ) {
            items(state.inboxes, key = { it.inbox.key }) { summary ->
                InboxTab(
                    summary = summary,
                    isSelected = summary.inbox == state.selectedTab,
                    onClick = { onSelectInbox(summary.inbox) },
                )
            }
        }
        trailing()
    }
}

@Composable
private fun InboxTab(
    summary: InboxSummary,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            // The selected inbox stands out on a tinted pill, as icons alone are easy to mix up.
            .background(if (isSelected) ElementTheme.colors.bgAccentSelected else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.padding(top = 6.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // The messengers as their icons, which all fit, with the account for one of several on a network.
            if (summary.inbox == Inbox.All || summary.inbox == Inbox.Bots || summary.inbox is Inbox.Space) {
                Text(
                    text = summary.label ?: summary.inbox.title(),
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = if (isSelected) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
                )
            } else {
                InboxBadge(
                    inbox = summary.inbox,
                    size = 26.dp,
                    borderColor = Color.Transparent,
                    modifier = Modifier
                        .alpha(if (isSelected) 1f else 0.5f)
                        .semantics { contentDescription = summary.inbox.key },
                )
                (summary.inbox as? Inbox.Network)?.name?.substringAfter(" · ", "")?.takeIf { it.isNotEmpty() }?.let { account ->
                    Text(
                        text = account,
                        style = ElementTheme.typography.fontBodySmMedium,
                        color = if (isSelected) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
            if (summary.unreadChats > 0) {
                UnreadIndicatorAtom(
                    count = if (LocalCalm.current.dots) 0 else summary.unreadChats.toLong(),
                    color = if (isSelected) ElementTheme.colors.iconAccentPrimary else ElementTheme.colors.iconQuaternary,
                )
            }
        }
        Box(
            modifier = Modifier
                .height(3.dp)
                .width(24.dp)
                .background(
                    color = if (isSelected) ElementTheme.colors.iconAccentPrimary else Color.Transparent,
                    shape = RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp),
                ),
        )
    }
}

/**
 * The accounts of the selected messenger when it has several, under the tabs: all of them, or one, each with its
 * photo, the one on the badges of its chats.
 */
@Composable
internal fun InboxAccounts(
    state: InboxState,
    onSelectInbox: (Inbox) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.accounts.isEmpty()) return
    val network = state.selectedTab
    LazyRow(modifier = modifier, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "all") {
            AccountChip(label = stringResource(R.string.screen_roomlist_inbox_all), isSelected = state.selected == network, onClick = { onSelectInbox(network) })
        }
        state.accounts.forEach { summary ->
            item(key = summary.inbox.key) {
                AccountChip(
                    label = summary.label.orEmpty(),
                    account = summary.account,
                    unread = summary.unreadChats,
                    isSelected = state.selected == summary.inbox,
                    onClick = { onSelectInbox(summary.inbox) },
                )
            }
        }
    }
}

@Composable
private fun AccountChip(label: String, isSelected: Boolean, onClick: () -> Unit, unread: Int = 0, account: OwnAccount? = null) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (isSelected) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtleSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        account?.let { OwnAccountBadge(account = it, size = 20.dp) }
        Text(
            text = label,
            style = ElementTheme.typography.fontBodySmMedium,
            color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            maxLines = 1,
        )
        if (unread > 0) {
            UnreadIndicatorAtom(count = unread.toLong(), color = if (isSelected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.iconAccentPrimary)
        }
    }
}

@Composable
internal fun Inbox.title(): String = when (this) {
    Inbox.All -> stringResource(R.string.screen_roomlist_inbox_all)
    Inbox.Matrix -> stringResource(R.string.screen_roomlist_inbox_matrix)
    Inbox.Bots -> stringResource(R.string.screen_roomlist_inbox_bots)
    // The bridge calls Messenger "Facebook Messenger": too long for a tab.
    is Inbox.Network -> name.removePrefix("Facebook ")
    is Inbox.Space -> roomId
    is Inbox.Account -> network
}

@PreviewsDayNight
@Composable
internal fun InboxTabsPreview() = ElementPreview {
    InboxTabs(
        state = InboxState(
            inboxes = persistentListOf(
                InboxSummary(Inbox.All, unreadChats = 14),
                InboxSummary(Inbox.Matrix, unreadChats = 2),
                InboxSummary(Inbox.Network("Telegram"), unreadChats = 12),
                InboxSummary(Inbox.Network("WhatsApp"), unreadChats = 0),
            ),
            selected = Inbox.All,
        ),
        onSelectInbox = {},
    )
}

/**
 * Every tab in full, folded out from the end of the tab row: the messengers, the user's spaces by their whole name,
 * Matrix and the bots, each with its unread chats, and a new space at the end.
 */
@Composable
internal fun InboxList(
    state: InboxState,
    onSelectInbox: (Inbox) -> Unit,
    onCreateSpaceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        state.inboxes.forEach { summary ->
            val isSelected = summary.inbox == state.selectedTab
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isSelected) ElementTheme.colors.bgAccentSelected else Color.Transparent)
                    .clickable { onSelectInbox(summary.inbox) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    if (summary.inbox is Inbox.Network || summary.inbox == Inbox.Matrix) {
                        InboxBadge(inbox = summary.inbox, size = 26.dp, borderColor = Color.Transparent)
                    } else {
                        Icon(
                            imageVector = if (summary.inbox == Inbox.Bots) CompoundIcons.Code() else if (summary.inbox == Inbox.All) CompoundIcons.Chat() else CompoundIcons.Space(),
                            contentDescription = null,
                            tint = ElementTheme.colors.iconSecondary,
                        )
                    }
                }
                Text(
                    text = summary.label ?: summary.inbox.title(),
                    style = ElementTheme.typography.fontBodyLgMedium,
                    color = if (isSelected) ElementTheme.colors.textActionAccent else ElementTheme.colors.textPrimary,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                if (summary.unreadChats > 0) {
                    UnreadIndicatorAtom(
                        count = if (LocalCalm.current.dots) 0 else summary.unreadChats.toLong(),
                        color = if (isSelected) ElementTheme.colors.iconAccentPrimary else ElementTheme.colors.iconQuaternary,
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onCreateSpaceClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Icon(imageVector = CompoundIcons.Plus(), contentDescription = null, tint = ElementTheme.colors.iconSecondary)
            }
            Text(
                text = stringResource(CommonStrings.action_create_space),
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textSecondary,
            )
        }
    }
}
