/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.inbox

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.home.impl.components.ArchivedChatsRow
import io.element.android.features.home.impl.components.RoomSummaryRow
import io.element.android.features.home.impl.inbox.SubspaceGroupRow
import io.element.android.features.home.impl.inbox.subspacePositions
import io.element.android.features.home.impl.scheduled.LocalScheduledRow
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// A swipe longer than this part of the width, or a quick flick, goes to the next tab.
private const val SWITCH_FRACTION = 0.3f
private const val FLICK_VELOCITY_DP = 600
private const val SLIDE_MS = 250

/**
 * The room list, which a sideways swipe moves to the tab beside the selected one, following the finger with that tab's
 * first chats next to it, like Telegram's folders. Picking a tab slides its list in the same way, from the side of the
 * tab, in one step even when it's several tabs away; picking one of a messenger's accounts doesn't move it.
 *
 * @param currentPage the chats [content] shows, kept to slide away when another tab is picked.
 */
@Composable
fun InboxSwipe(
    inboxState: InboxState?,
    currentPage: InboxPage?,
    contentPadding: PaddingValues,
    onSelectInbox: (Inbox) -> Unit,
    modifier: Modifier = Modifier,
    // Brings the list to its top, done while it's out of sight, so a tab comes in as its preview showed it.
    scrollToTop: suspend () -> Unit = {},
    content: @Composable () -> Unit,
) {
    if (inboxState == null) {
        Box(modifier) { content() }
        return
    }
    val tabs = inboxState.inboxes.map { it.inbox }
    val tab = inboxState.selectedTab
    val index = tabs.indexOf(tab)
    val previous = tabs.getOrNull(index - 1)
    val next = tabs.getOrNull(index + 1)

    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnSelectInbox by rememberUpdatedState(onSelectInbox)
    val flickVelocity = with(LocalDensity.current) { FLICK_VELOCITY_DP.dp.toPx() }

    // What was shown before the tab changed, which slides away while the new tab slides in.
    val shown = remember { ShownTab(tab, currentPage) }
    val leaving = remember(tab) { shown.tab to shown.page }
    shown.tab = tab
    shown.page = currentPage
    // The tab the list is settled on; until the slide to a newly picked one starts, the list is held aside.
    var settledTab by remember { mutableStateOf(tab) }
    var swipedTo by remember { mutableStateOf<Inbox?>(null) }
    var leavingPage by remember { mutableStateOf<InboxPage?>(null) }
    val isSwiping by remember { derivedStateOf { offset.value != 0f } }

    BoxWithConstraints(modifier.clipToBounds()) {
        val width = constraints.maxWidth.toFloat()
        // The side a newly picked tab comes from: the right for a tab further right.
        val direction = (tabs.indexOf(tab) - currentTabs.indexOf(leaving.first)).sign.toFloat()

        LaunchedEffect(tab) {
            if (tab == settledTab) return@LaunchedEffect
            if (swipedTo == tab) {
                // Swiped there: its chats are already in place.
                offset.snapTo(0f)
            } else {
                leavingPage = leaving.second
                offset.snapTo(direction * width)
                scrollToTop()
                settledTab = tab
                offset.animateTo(0f, tween(SLIDE_MS))
                leavingPage = null
            }
            settledTab = tab
            swipedTo = null
        }

        fun translation(): Float = when {
            tab == settledTab -> offset.value
            swipedTo == tab -> 0f
            else -> direction * width
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(previous, next, width) {
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onHorizontalDrag = { change, amount ->
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val min = if (next != null) -width else 0f
                            val max = if (previous != null) width else 0f
                            scope.launch { offset.snapTo((offset.value + amount).coerceIn(min, max)) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, tween(SLIDE_MS)) } },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity().x
                            val value = offset.value
                            val target = when {
                                value < 0 && (value < -width * SWITCH_FRACTION || velocity < -flickVelocity) -> next
                                value > 0 && (value > width * SWITCH_FRACTION || velocity > flickVelocity) -> previous
                                else -> null
                            }
                            scope.launch {
                                if (target == null || target !in currentTabs) {
                                    offset.animateTo(0f, tween(SLIDE_MS))
                                } else {
                                    offset.animateTo(if (target == next) -width else width, tween(SLIDE_MS))
                                    // The list is out of sight now: it comes back with the next tab's chats, from the top.
                                    scrollToTop()
                                    swipedTo = target
                                    currentOnSelectInbox(target)
                                }
                            }
                        },
                    )
                }
        ) {
            Box(Modifier.fillMaxSize().graphicsLayer { translationX = translation() }) {
                content()
            }
            // Beside the list: the tabs a swipe goes to, or the tab a slide leaves.
            val leavingNow = leavingPage ?: leaving.second.takeIf { tab != settledTab && swipedTo != tab }
            if (leavingNow != null) {
                PagePreview(leaving.first, leavingNow, inboxState, contentPadding, Modifier.graphicsLayer { translationX = translation() - direction * width })
            } else if (isSwiping) {
                previous?.let { tab -> inboxState.pages[tab]?.let { tab to it } }?.let { (tab, page) ->
                    PagePreview(tab, page, inboxState, contentPadding, Modifier.graphicsLayer { translationX = translation() - width })
                }
                next?.let { tab -> inboxState.pages[tab]?.let { tab to it } }?.let { (tab, page) ->
                    PagePreview(tab, page, inboxState, contentPadding, Modifier.graphicsLayer { translationX = translation() + width })
                }
            }
        }
    }
}

private class ShownTab(var tab: Inbox, var page: InboxPage?)

/** How a tab's list starts, as the list shows it, to look at while sliding: it can't be used from here. */
@Composable
private fun PagePreview(tab: Inbox, page: InboxPage, inboxState: InboxState, contentPadding: PaddingValues, modifier: Modifier) {
    Column(
        modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        if (page.accounts.isNotEmpty()) {
            InboxAccounts(
                state = inboxState.copy(selected = tab, accounts = page.accounts),
                onSelectInbox = {},
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        LocalScheduledRow.current?.let { row ->
            row()
            HorizontalDivider()
        }
        page.archivedChats?.let { archivedChats ->
            ArchivedChatsRow(summary = archivedChats, onClick = {})
            HorizontalDivider()
        }
        val communities = subspacePositions(page.rooms, page.subspaces, afterPinned = true)
        page.rooms.forEachIndexed { index, room ->
            communities[index]?.forEach { SubspaceGroupRow(group = it, onRoomClick = {}, eventSink = {}) }
            RoomSummaryRow(
                room = room,
                hideInviteAvatars = false,
                isInviteSeen = true,
                onClick = {},
                showPinned = room.isFavorite,
                eventSink = {},
            )
            HorizontalDivider()
        }
    }
}
