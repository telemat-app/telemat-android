/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.people

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList

/**
 * The person whose chats were just changed, or the chat that was looked for: the list goes to their row and lights it up, for
 * it to be seen.
 */
@Stable
class ShownPerson {
    var roomId by mutableStateOf<RoomId?>(null)
}

/** How far down the list a chat is looked for. */
private const val MAX_LOADED_TO_FIND = 1_500

val LocalShownPerson = staticCompositionLocalOf<ShownPerson?> { null }

private fun RoomListRoomSummary.has(id: RoomId) = roomId == id || personChats.any { it.roomId == id }

/** @param firstIndex the list's index of the first of [rooms]. */
@Composable
internal fun ScrollToShownPerson(rooms: ImmutableList<RoomListRoomSummary>, listState: LazyListState, firstIndex: Int) {
    val id = LocalShownPerson.current?.roomId ?: return
    val index = rooms.indexOfFirst { it.has(id) }
    LaunchedEffect(id, index, if (index < 0) rooms.size else 0) {
        if (index < 0) {
            // Further down than what's loaded: the end of the list loads more.
            if (rooms.size < MAX_LOADED_TO_FIND) listState.scrollToItem(rooms.lastIndex.coerceAtLeast(0) + firstIndex)
            return@LaunchedEffect
        }
        val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == index + firstIndex }
        if (!isVisible) listState.animateScrollToItem(index + firstIndex)
    }
}

internal fun Modifier.lightUpShownPerson(room: RoomListRoomSummary): Modifier = composed {
    val shown = LocalShownPerson.current
    val id = shown?.roomId
    if (id == null || !room.has(id)) return@composed this
    val alpha = remember(id) { Animatable(1f) }
    LaunchedEffect(id) {
        alpha.animateTo(0f, tween(durationMillis = 1600))
        shown.roomId = null
    }
    border(2.dp, ElementTheme.colors.borderFocused.copy(alpha = alpha.value), RoundedCornerShape(12.dp))
}
