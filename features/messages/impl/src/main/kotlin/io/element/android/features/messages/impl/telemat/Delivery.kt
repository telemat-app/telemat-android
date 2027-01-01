/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.asBridgeBot
import io.element.android.libraries.matrix.api.timeline.item.TimelineItemDebugInfo
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.ui.messages.reply.eventId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber

/** Why a message isn't on the messenger, as its bridge says. */
data class DeliveryFailure(
    /** The messenger it didn't reach. */
    val network: String,
    /** It surely isn't there; else nobody knows. */
    val isCertain: Boolean,
    val reason: String,
    /** Sending it once more can help. */
    val canRetry: Boolean,
)

private val UNDELIVERED = Regex("^\u26a0\ufe0f? Your message (was not|may not have been) bridged: ([\\s\\S]+)$")

// Trying again changes nothing about these.
private val PERMANENT = Regex("unsupported|not supported|not allowed|too (large|long)|not been configured", RegexOption.IGNORE_CASE)

internal fun parseDeliveryFailure(notice: String, network: String): DeliveryFailure? {
    val (certainty, reason) = UNDELIVERED.find(notice)?.destructured ?: return null
    return DeliveryFailure(
        network = network,
        isCertain = certainty == "was not",
        reason = reason.trim(),
        canRetry = !PERMANENT.containsMatchIn(reason),
    )
}

/**
 * Shows what a bridge says about the user's messages it couldn't pass on, in notices of its own that answer them, on the
 * messages instead. A message sent again leaves nothing behind.
 */
internal fun List<TimelineItem>.withDeliveryFailures(): List<TimelineItem> {
    val failures = mutableMapOf<EventId, DeliveryFailure>()
    val notices = mutableMapOf<TimelineItem, EventId>()
    for (item in this) {
        val event = item as? TimelineItem.Event ?: continue
        val content = event.content as? TimelineItemNoticeContent ?: continue
        // Anyone else could write the same.
        val (_, network) = event.senderId.asBridgeBot() ?: continue
        val messageId = event.inReplyTo?.eventId() ?: continue
        val failure = parseDeliveryFailure(content.body, network) ?: continue
        failures.getOrPut(messageId) { failure }
        notices[item] = messageId
    }
    if (failures.isEmpty()) return this
    val loaded = mapNotNull { (it as? TimelineItem.Event)?.eventId }.toSet()
    return mapNotNull { item ->
        val event = item as? TimelineItem.Event ?: return@mapNotNull item
        val failure = failures[event.eventId]
        when {
            // Without the message, the notice is all there is.
            notices[item]?.let { it in loaded } == true -> null
            failure == null || !event.isMine -> item
            event.content is TimelineItemRedactedContent -> null
            else -> event.copy(deliveryFailure = failure)
        }
    }
}

/** What to send for a message to be there once more, as its type and content. */
internal fun copyOf(message: TimelineItemDebugInfo): Pair<String, String>? {
    val original = JSONObject(message.originalJson ?: return null)
    val content = original.optJSONObject("content") ?: return null
    val edited = message.latestEditedJson?.let(::JSONObject)?.optJSONObject("content")?.optJSONObject("m.new_content")
    if (edited != null) {
        // An edit lacks what the message answers.
        content.optJSONObject("m.relates_to")?.let { edited.put("m.relates_to", it) }
    }
    return original.optString("type", "m.room.message") to (edited ?: content).toString()
}

/** Sends messages that didn't reach the messenger again. */
@SingleIn(RoomScope::class)
@Inject
class DeliveryRetry(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    private val _retrying = MutableStateFlow<Set<EventId>>(emptySet())
    val retrying: StateFlow<Set<EventId>> = _retrying.asStateFlow()

    // Sent again, though the ones that didn't arrive couldn't be removed yet.
    private val resent = mutableSetOf<EventId>()

    /** Sends a message again, at the end of the chat, and removes the one that didn't arrive. */
    fun retry(event: TimelineItem.Event) {
        val eventId = event.eventId ?: return
        if (eventId in _retrying.value) return
        _retrying.update { it + eventId }
        client.sessionCoroutineScope.launch {
            runCatchingExceptions {
                if (eventId !in resent) {
                    val (type, content) = copyOf(event.debugInfo) ?: error("No content")
                    room.sendRaw(type, content).getOrThrow()
                    resent += eventId
                }
                room.liveTimeline.redactEvent(eventId.toEventOrTransactionId(), reason = null).getOrThrow()
            }.onFailure {
                // The message stays as it was, to try once more.
                Timber.w(it, "Failed to send a message again")
                snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?"))
            }
            _retrying.update { it - eventId }
        }
    }
}
