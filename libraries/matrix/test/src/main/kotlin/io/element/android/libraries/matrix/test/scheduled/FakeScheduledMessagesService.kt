/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.scheduled

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.media.GalleryItemInfo
import io.element.android.libraries.matrix.api.scheduled.ScheduledFile
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessagesService
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.api.scheduled.UploadedFile
import kotlinx.coroutines.flow.MutableStateFlow

class FakeScheduledMessagesService(
    override val messages: MutableStateFlow<List<ScheduledMessage>> = MutableStateFlow(emptyList()),
) : ScheduledMessagesService {
    override suspend fun refresh(): Result<Unit> = Result.success(Unit)

    private val _relations = mutableListOf<ScheduledRelation>()
    val relations: List<ScheduledRelation> = _relations

    var uploadFilesResult: suspend (List<GalleryItemInfo>) -> Result<Unit> = { Result.success(Unit) }
    var scheduleFilesResult: Result<Unit> = Result.success(Unit)
    private var caption: String? = null

    override suspend fun schedule(roomId: RoomId, body: String, htmlBody: String?, sendAtMillis: Long, relation: ScheduledRelation): Result<Unit> {
        _relations += relation
        messages.value += ScheduledMessage("delay${messages.value.size}", roomId, body, sendAtMillis)
        return Result.success(Unit)
    }

    override suspend fun uploadFiles(
        roomId: RoomId,
        files: List<GalleryItemInfo>,
        caption: String?,
        formattedCaption: String?,
    ): Result<List<UploadedFile>> {
        this.caption = caption
        return uploadFilesResult(files).map { files.map { UploadedFile(it.file.name) } }
    }

    override suspend fun scheduleFiles(
        roomId: RoomId,
        files: List<UploadedFile>,
        sendAtMillis: Long,
        relation: ScheduledRelation,
    ): Result<Unit> = scheduleFilesResult.onSuccess {
        _relations += relation
        messages.value += ScheduledMessage(
            delayId = "delay${messages.value.size}",
            roomId = roomId,
            body = caption.orEmpty(),
            sendAtMillis = sendAtMillis,
            files = files.map { ScheduledFile(it.content, ScheduledFile.Kind.Other, preview = null) },
        )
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
