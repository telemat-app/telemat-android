/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.deleted

import android.net.Uri
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.deleted.DeletedFile
import io.element.android.libraries.matrix.api.deleted.DeletedMessage
import io.element.android.libraries.matrix.api.deleted.DeletedMessagesService
import io.element.android.libraries.matrix.impl.util.request
import io.element.android.libraries.matrix.impl.util.source
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.Client
import timber.log.Timber

class RustDeletedMessagesService(
    private val client: Client,
    private val sessionDispatcher: CoroutineDispatcher,
) : DeletedMessagesService {
    private val _isOnByDefault = MutableStateFlow<Boolean?>(null)
    override val isOnByDefault: StateFlow<Boolean?> = _isOnByDefault.asStateFlow()

    @Volatile
    override var hasCopies: Boolean = false
        private set

    override suspend fun refresh() = withContext(sessionDispatcher) {
        runCatchingExceptions { client.request(PATH) }
            .onSuccess { (code, json) ->
                when {
                    json != null -> {
                        hasCopies = json.optBoolean("has_copies", true)
                        _isOnByDefault.value = json.optBoolean("on")
                    }
                    code == 404 -> _isOnByDefault.value = null
                }
            }
            .onFailure { Timber.w(it, "Couldn't ask whether deleted messages are kept") }
        Unit
    }

    override suspend fun get(roomId: RoomId, eventId: EventId): Result<DeletedMessage?> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val (code, json) = client.request("$PATH?event_id=${Uri.encode(eventId.value)}")
            if (code == 404) return@runCatchingExceptions null
            json ?: error("Getting a deleted message failed: HTTP $code")
            val original = json.getJSONObject("event").readable(roomId)
            val edit = json.optJSONObject("edit")?.readable(roomId)
            json.toDeletedMessage(original, edit)
        }
    }

    /** The content of an event, decrypted, or null if this device can't read it. */
    private suspend fun JSONObject.readable(roomId: RoomId): JSONObject? {
        val content = getJSONObject("content")
        if (getString("type") != "m.room.encrypted") return content
        return runCatchingExceptions {
            client.getRoom(roomId.value)?.use { it.decryptOwnContent(content.toString()) }?.let(::JSONObject)
        }
            .onFailure { Timber.w(it, "Couldn't decrypt a deleted message") }
            .getOrNull()
    }

    override suspend fun erase(eventId: EventId?): Result<Unit> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val body = if (eventId == null) JSONObject().put("all", true) else JSONObject().put("event_id", eventId.value)
            val (code, json) = client.request("${PATH}_erase", body)
            json ?: error("Erasing deleted messages failed: HTTP $code")
            Unit
        }
    }

    companion object {
        private const val PATH = "/_synapse/client/telemat/deleted"

        /** From the homeserver's answer, and the readable contents of the message and its last edit. */
        internal fun JSONObject.toDeletedMessage(original: JSONObject?, edit: JSONObject?): DeletedMessage {
            val event = getJSONObject("event")
            val content = edit?.optJSONObject("m.new_content") ?: original
            val source = content?.source("url", "file")
            val body = content?.optString("body")?.takeIf { it.isNotEmpty() }
            val name = content?.optString("filename")?.takeIf { it.isNotEmpty() } ?: body
            val info = content?.optJSONObject("info")
            return DeletedMessage(
                eventId = EventId(event.getString("event_id")),
                sender = UserId(event.getString("sender")),
                sentAtMillis = event.getLong("origin_server_ts"),
                wasEdited = !isNull("edit"),
                deletedBy = UserId(getString("deleted_by")),
                deletedAtMillis = getLong("deleted_at"),
                // A file without a caption has its name as the body.
                text = body.takeIf { source == null || body != name },
                file = source?.let {
                    DeletedFile(
                        name = name ?: "file",
                        mimeType = info?.optString("mimetype")?.takeIf { it.isNotEmpty() } ?: when (content.optString("msgtype")) {
                            "m.image" -> MimeTypes.Images
                            "m.video" -> MimeTypes.Mp4
                            "m.audio" -> MimeTypes.Ogg
                            else -> MimeTypes.OctetStream
                        },
                        size = info?.optLong("size")?.takeIf { it > 0 },
                        source = it,
                        thumbnail = info?.source("thumbnail_url", "thumbnail_file"),
                    )
                },
                isUnreadable = content == null,
            )
        }
    }
}
