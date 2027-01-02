/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import com.google.common.truth.Truth.assertThat
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.aRoomListRoomSummary
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.draft.DraftSync.UnsentDraft
import org.junit.Test

class DraftsTest {
    private fun chat(id: String, at: Long, pinned: Boolean = false) =
        aRoomListRoomSummary(id = "!$id:s", name = id).copy(latestEventTimestamp = at, isFavorite = pinned)

    private fun List<RoomListRoomSummary>.with(vararg drafts: Pair<String, Long>, drafted: List<RoomListRoomSummary> = emptyList()) = withDrafts(
        drafts = drafts.associate { (id, at) -> RoomId("!$id:s") to UnsentDraft("to $id", at) },
        drafted = drafted,
        isPinned = { it.isFavorite },
        formatTime = { "at $it" },
    )

    private val list = listOf(chat("pinned", at = 10, pinned = true), chat("a", at = 90), chat("b", at = 80), chat("c", at = 70))

    @Test
    fun `a chat with a draft goes up to where it was written`() {
        val result = list.with("c" to 85L)
        assertThat(result.map { it.name }).containsExactly("pinned", "a", "c", "b").inOrder()
        assertThat(result[2].draft).isEqualTo("to c")
        assertThat(result[2].timestamp).isEqualTo("at 85")
    }

    @Test
    fun `a chat further down than the list is loaded comes up too`() {
        val result = list.with("far" to 100L, drafted = listOf(chat("far", at = 1)))
        assertThat(result.map { it.name }).containsExactly("pinned", "far", "a", "b", "c").inOrder()
    }

    @Test
    fun `an older draft, and one in a pinned chat, don't move it`() {
        val result = list.with("b" to 5L, "pinned" to 200L)
        assertThat(result.map { it.name }).containsExactly("pinned", "a", "b", "c").inOrder()
        assertThat(result.map { it.draft }).containsExactly("to pinned", null, "to b", null).inOrder()
    }

    @Test
    fun `several drafts are in their order`() {
        val result = list.with("c" to 300L, "b" to 400L)
        assertThat(result.map { it.name }).containsExactly("pinned", "b", "c", "a").inOrder()
    }
}
