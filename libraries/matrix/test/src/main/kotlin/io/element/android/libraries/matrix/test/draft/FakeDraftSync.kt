/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.draft

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.draft.DraftSync
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

class FakeDraftSync : DraftSync {
    override val unsent = kotlinx.coroutines.flow.MutableStateFlow<Map<RoomId, DraftSync.UnsentDraft>>(emptyMap())
    override fun settle(roomId: RoomId, text: String) = Unit

    val remoteDrafts = MutableSharedFlow<DraftSync.RemoteDraft>()

    override fun start() = Unit
    override fun noteText(roomId: RoomId, text: String) = Unit
    override fun publish(roomId: RoomId, text: String) = Unit
    override fun remoteDrafts(roomId: RoomId): Flow<DraftSync.RemoteDraft> = remoteDrafts
}
