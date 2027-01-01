/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.deleted

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.deleted.DeletedMessage
import io.element.android.libraries.matrix.api.deleted.DeletedMessagesService
import kotlinx.coroutines.flow.MutableStateFlow

class FakeDeletedMessagesService(
    override val isOnByDefault: MutableStateFlow<Boolean?> = MutableStateFlow(null),
    private val messages: MutableMap<EventId, DeletedMessage> = mutableMapOf(),
) : DeletedMessagesService {
    override val hasCopies get() = messages.isNotEmpty()

    override suspend fun refresh() = Unit

    override suspend fun get(roomId: RoomId, eventId: EventId): Result<DeletedMessage?> = Result.success(messages[eventId])

    override suspend fun erase(eventId: EventId?): Result<Unit> {
        if (eventId == null) messages.clear() else messages.remove(eventId)
        return Result.success(Unit)
    }
}
