/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.scheduled

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessagesService
import kotlinx.coroutines.flow.MutableStateFlow

class FakeScheduledMessagesService(
    override val messages: MutableStateFlow<List<ScheduledMessage>> = MutableStateFlow(emptyList()),
) : ScheduledMessagesService {
    override suspend fun refresh(): Result<Unit> = Result.success(Unit)

    override suspend fun schedule(roomId: RoomId, body: String, htmlBody: String?, sendAtMillis: Long): Result<Unit> {
        messages.value += ScheduledMessage("delay${messages.value.size}", roomId, body, sendAtMillis)
        return Result.success(Unit)
    }

    override suspend fun replace(delayId: String, body: String, sendAtMillis: Long): Result<Unit> {
        val old = messages.value.firstOrNull { it.delayId == delayId } ?: return Result.failure(IllegalStateException("No $delayId"))
        cancel(delayId)
        return schedule(old.roomId, body, null, sendAtMillis)
    }

    override suspend fun cancel(delayId: String): Result<Unit> {
        messages.value = messages.value.filterNot { it.delayId == delayId }
        return Result.success(Unit)
    }

    override suspend fun sendNow(delayId: String): Result<Unit> = cancel(delayId)
}
