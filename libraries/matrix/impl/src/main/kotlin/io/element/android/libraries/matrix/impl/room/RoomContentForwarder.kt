/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import io.element.android.libraries.core.coroutine.parallelMap
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.bridgeOf
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.ForwardEventException
import io.element.android.libraries.matrix.impl.roomlist.roomOrNull
import io.element.android.libraries.matrix.api.transcript.KnownTranscripts
import io.element.android.libraries.matrix.api.transcript.TRANSCRIPT_KEY
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.MessageType
import org.matrix.rustcomponents.sdk.MsgLikeKind
import org.matrix.rustcomponents.sdk.RoomListService
import org.matrix.rustcomponents.sdk.RoomMessageEventContentWithoutRelation
import org.matrix.rustcomponents.sdk.Timeline
import org.matrix.rustcomponents.sdk.TimelineItemContent
import org.matrix.rustcomponents.sdk.contentWithoutRelationFromMessage
import kotlin.time.Duration.Companion.milliseconds

/**
 * Helper to forward event contents from a room to a set of other rooms.
 * @param roomListService the [RoomListService] to fetch room instances to forward the event to
 */
class RoomContentForwarder(
    private val roomListService: RoomListService,
) {
    /**
     * Forwards the events with the given [eventIds] from the [fromTimeline] to the given [toRoomIds].
     * The events are sent to each room in the order they are provided in [eventIds], it is up to the caller to sort them.
     * @param fromTimeline the room to forward the events from
     * @param eventIds the ids of the events to forward, in the order they must be sent
     * @param toRoomIds the ids of the rooms to forward the events to
     * @param timeoutMs the maximum time in milliseconds to wait for an event to be sent to a room
     */
    suspend fun forward(
        fromTimeline: Timeline,
        eventIds: List<EventId>,
        toRoomIds: List<RoomId>,
        timeoutMs: Long = 5000L
    ) {
        val contents = eventIds.map { eventId ->
            val timelineEvent = fromTimeline.getEventTimelineItemByEventId(eventId.value)
            val content = timelineEvent.content as? TimelineItemContent.MsgLike ?: throw ForwardEventException(toRoomIds)
            val message = content.content.kind as? MsgLikeKind.Message ?: throw ForwardEventException(toRoomIds)
            withTranscript(eventId, message.content.msgType, timelineEvent.lazyProvider.debugInfo().originalJson)
                ?.let { Forwarded.Raw(it) }
                ?: galleryItems(message.content.msgType, timelineEvent.lazyProvider.debugInfo().originalJson)
                    ?.let { Forwarded.Gallery(contentWithoutRelationFromMessage(message.content), it) }
                ?: Forwarded.Content(contentWithoutRelationFromMessage(message.content))
        }
        val targetRooms = toRoomIds.toSet().mapNotNull { roomId -> roomListService.roomOrNull(roomId) }
        val failedForwardingTo = mutableSetOf<RoomId>()
        targetRooms.parallelMap { room ->
            room.use { targetRoom ->
                runCatchingExceptions {
                    val isBridged = bridgeOf(targetRoom.roomInfo().creators.orEmpty().map(::UserId)) != null
                    targetRoom.timeline().use { timeline ->
                        // Send the contents sequentially, so that they are received in the same order
                        contents.forEach { content ->
                            withTimeout(timeoutMs.milliseconds) {
                                when (content) {
                                    is Forwarded.Content -> timeline.send(content.content)
                                    is Forwarded.Raw -> targetRoom.sendRaw("m.room.message", content.json, null)
                                    is Forwarded.Gallery -> if (isBridged) {
                                        content.items.forEach { targetRoom.sendRaw("m.room.message", it, null) }
                                    } else {
                                        timeline.send(content.content)
                                    }
                                }
                            }
                        }
                    }
                }
            }.onFailure {
                failedForwardingTo.add(RoomId(room.id()))
            }
        }

        if (failedForwardingTo.isNotEmpty()) {
            throw ForwardEventException(failedForwardingTo.toList())
        }
    }

    /**
     * The content of a voice, audio or video message with its text added, when it's known, so whoever it's forwarded
     * to can read it too (telemat-server docs/FORMAT.md); null for other messages and unknown texts.
     */
    private fun withTranscript(eventId: EventId, msgType: MessageType, originalJson: String?): String? {
        if (msgType !is MessageType.Audio && msgType !is MessageType.Video) return null
        val content = runCatching { JSONObject(originalJson ?: return null).getJSONObject("content") }.getOrNull() ?: return null
        val text = KnownTranscripts.get(eventId)
            ?: content.optJSONObject(TRANSCRIPT_KEY)?.optString("text")?.takeIf { it.isNotBlank() }
            ?: return null
        content.remove("m.relates_to")
        content.remove("m.new_content")
        content.put(TRANSCRIPT_KEY, JSONObject().put("text", text))
        return content.toString()
    }

    /** What's in an album, each a message of its own, for the bridges, which don't take albums; null for other messages. */
    private fun galleryItems(msgType: MessageType, originalJson: String?): List<String>? {
        if (msgType !is MessageType.Gallery) return null
        return runCatching {
            val items = JSONObject(originalJson ?: return null).getJSONObject("content").getJSONArray("itemtypes")
            (0 until items.length()).map { index ->
                val item = items.getJSONObject(index)
                item.put("msgtype", item.remove("itemtype"))
                if (!item.has("body")) item.put("body", item.optString("filename"))
                item.toString()
            }
        }.getOrNull()
    }

    private sealed interface Forwarded {
        data class Gallery(val content: RoomMessageEventContentWithoutRelation, val items: List<String>) : Forwarded
        data class Content(val content: RoomMessageEventContentWithoutRelation) : Forwarded
        data class Raw(val json: String) : Forwarded
    }
}
