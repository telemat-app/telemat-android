/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.roomlist

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.All
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Any
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Category
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.DeduplicateVersions
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Favourite
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Identifiers
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Invite
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Joined
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.LowPriority
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.NonFavorite
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.NonLowPriority
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.NonLeft
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.NonSpace
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.None
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.NormalizedMatchRoomName
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.ReadReceipts
import org.matrix.rustcomponents.sdk.RoomListEntriesDynamicFilterKind.Space
import uniffi.matrix_sdk_ui.RoomListFilterCategory
import uniffi.matrix_sdk_ui.RoomListFilterReadReceipts

/**
 * Mapper for converting RoomListFilter to Rust SDK filter kinds.
 */
internal object RoomListFilterMapper {
    /**
     * Base rust filters to always apply across all room lists.
     * These filters ensure we show:
     * - Non-space, non-left rooms (regular rooms user is part of)
     * - OR space invites (pending space invitations)
     * - With version deduplication enabled
     */
    private val RUST_BASE_FILTERS = listOf(
        Any(
            listOf(
                All(listOf(NonSpace, NonLeft)),
                All(listOf(Space, Invite)),
            )
        ),
        DeduplicateVersions
    )

    /**
     * Converts a RoomListFilter to a Rust SDK RoomListEntriesDynamicFilterKind.
     * Applies base filters along with the provided filter.
     *
     * @param chatNames Telemat: the user's own names for rooms, which a search by name finds too.
     */
    fun toRustFilter(filter: RoomListFilter, chatNames: Map<RoomId, String> = emptyMap()): RoomListEntriesDynamicFilterKind {
        return All(RUST_BASE_FILTERS + mapFilter(filter, chatNames))
    }

    /**
     * Maps a RoomListFilter to its Rust SDK equivalent.
     * This replaces the previous RoomListFilter.into() extension function.
     */
    private fun mapFilter(filter: RoomListFilter, chatNames: Map<RoomId, String>): RoomListEntriesDynamicFilterKind {
        return when (filter) {
            is RoomListFilter.All -> All(filters = filter.filters.map { mapFilter(it, chatNames) })
            is RoomListFilter.Any -> Any(filters = filter.filters.map { mapFilter(it, chatNames) })
            is RoomListFilter.Identifiers -> Identifiers(identifiers = filter.values.map { it.value })
            RoomListFilter.None -> None
            RoomListFilter.Category.Group -> Category(RoomListFilterCategory.GROUP)
            RoomListFilter.Category.People -> Category(RoomListFilterCategory.PEOPLE)
            RoomListFilter.Category.Space -> Space
            RoomListFilter.Favorite -> Favourite
            RoomListFilter.LowPriority -> LowPriority
            RoomListFilter.NonLowPriority -> NonLowPriority
            RoomListFilter.NonFavorite -> NonFavorite
            RoomListFilter.Unread -> ReadReceipts(RoomListFilterReadReceipts.NOTIFICATIONS)
            RoomListFilter.Mentions -> ReadReceipts(RoomListFilterReadReceipts.MENTIONS)
            is RoomListFilter.NormalizedMatchRoomName -> {
                val byName = NormalizedMatchRoomName(pattern = filter.pattern)
                val byOwnName = chatNames.filterValues { it.contains(filter.pattern.trim(), ignoreCase = true) }.keys
                if (byOwnName.isEmpty()) byName else Any(filters = listOf(byName, Identifiers(identifiers = byOwnName.map { it.value })))
            }
            RoomListFilter.Joined -> Joined
            RoomListFilter.Invite -> Invite
        }
    }
}
