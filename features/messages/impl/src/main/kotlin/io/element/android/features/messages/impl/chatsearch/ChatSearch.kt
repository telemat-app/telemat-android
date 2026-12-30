/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.chatsearch

import android.net.Uri
import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CreateTimelineParams
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.getAvatarUrl
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.network.HomeserverApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

class SearchPage(
    val items: List<FoundItem>,
    /** Whether there may be older ones. */
    val hasMore: Boolean,
)

/**
 * Search in one chat like Telegram's: by category, words, and from a date back. The homeserver does it
 * (chat_search.py in telemat-server); what it can't read, encrypted chats, or where it's another server, is read here
 * page by page and sorted by the same rules.
 */
@Inject
class ChatSearch(
    private val room: JoinedRoom,
    private val api: HomeserverApi,
    private val dispatchers: CoroutineDispatchers,
) {
    /** Results of one search, read page by page. To be closed. */
    fun search(params: SearchParams): Results = Results(params)

    /** The first message sent on or after a time, or null. */
    suspend fun firstEventFrom(timestamp: Long): EventId? = eventAt(timestamp, "f")

    private suspend fun eventAt(timestamp: Long, direction: String): EventId? = try {
        api.get(
            sessionId = room.sessionId,
            path = "/_matrix/client/v1/rooms/${Uri.encode(room.roomId.value)}/timestamp_to_event",
            query = mapOf("ts" to timestamp, "dir" to direction),
        ).string("event_id")?.let(::EventId)
    } catch (e: HomeserverApi.HttpException) {
        if (e.code != 404) throw e
        null
    }

    inner class Results(private val params: SearchParams) : AutoCloseable {
        private var isOnServer = room.info().isEncrypted != true && room.sessionId.domainName !in serversWithoutSearch
        private var from: String? = null
        private var scan: Scan? = null

        suspend fun next(): SearchPage {
            if (isOnServer) {
                searchOnServer()?.let { return it }
                isOnServer = false
            }
            val scan = scan ?: startScan()?.also { scan = it } ?: return SearchPage(emptyList(), hasMore = false)
            return scan.next()
        }

        /** A page from the homeserver, or null when it doesn't have the search. */
        private suspend fun searchOnServer(): SearchPage? {
            val result = try {
                api.get(
                    sessionId = room.sessionId,
                    path = "/_synapse/client/telemat/search",
                    query = mapOf(
                        "room_id" to room.roomId.value,
                        "kind" to params.kind.apiName,
                        "limit" to PAGE_SIZE,
                        "q" to params.query.trim().ifEmpty { null },
                        "before" to params.before,
                        "from" to from,
                    ),
                )
            } catch (e: HomeserverApi.HttpException) {
                if (e.code != 404) throw e
                room.sessionId.domainName?.let(serversWithoutSearch::add)
                return null
            }
            from = result.string("end")
            val senders = result.optJSONObject("senders")
            val items = result.optJSONArray("events").objects().flatMap { event ->
                val userId = event.string("sender") ?: return@flatMap emptyList()
                val profile = senders?.optJSONObject(userId)
                findIn(
                    content = event.optJSONObject("content") ?: return@flatMap emptyList(),
                    eventId = EventId(event.string("event_id") ?: return@flatMap emptyList()),
                    sender = FoundSender(UserId(userId), profile?.string("displayname"), profile?.string("avatar_url")),
                    timestamp = event.optLong("origin_server_ts"),
                    params = params,
                )
            }
            return SearchPage(items, hasMore = from != null)
        }

        private suspend fun startScan(): Scan? {
            val start = eventAt(params.before?.minus(1) ?: System.currentTimeMillis(), "b") ?: return null
            return Scan(room.createTimeline(CreateTimelineParams.Focused(start)).getOrThrow(), params)
        }

        override fun close() {
            scan?.close()
        }
    }

    /** Reads the chat's messages back from where a timeline starts, which decrypts them, for those searched for. */
    private inner class Scan(private val timeline: Timeline, private val params: SearchParams) : AutoCloseable {
        private val scope = CoroutineScope(SupervisorJob() + dispatchers.computation)
        private val seen = mutableSetOf<EventId>()

        // Subscribed for as long as the search goes on: the timeline forgets its items otherwise.
        private val timelineItems: SharedFlow<List<MatrixTimelineItem>> =
            timeline.timelineItems.shareIn(scope, SharingStarted.Eagerly, replay = 1)

        /** The next ones: maybe none yet, with more to read. */
        suspend fun next(): SearchPage {
            val found = newlyRead().toMutableList()
            var hasMore = timeline.backwardPaginationStatus.value.hasMoreToLoad
            var pages = 0
            while (hasMore && found.size < PAGE_SIZE && pages++ < SCAN_PAGES) {
                timeline.paginate(Timeline.PaginationDirection.BACKWARDS)
                    .onFailure { Timber.w(it, "Failed to read older messages to search") }
                    .getOrThrow()
                found += newlyRead()
                hasMore = timeline.backwardPaginationStatus.value.hasMoreToLoad
            }
            return SearchPage(found, hasMore)
        }

        @OptIn(FlowPreview::class)
        private suspend fun newlyRead(): List<FoundItem> {
            // A page's messages come in one after another.
            val items = timelineItems.debounce(SETTLE_TIME).first()
            return withContext(dispatchers.io) {
                items.asReversed()
                    .filterIsInstance<MatrixTimelineItem.Event>()
                    .filter { item -> item.eventId?.let(seen::add) == true }
                    .filter { params.before == null || it.event.timestamp < params.before }
                    .flatMap { find(it.event) }
            }
        }

        private fun find(event: EventTimelineItem): List<FoundItem> {
            val json = event.timelineItemDebugInfoProvider()
            val original = json.originalJson?.let(::JSONObject)?.takeIf { it.string("type") == "m.room.message" } ?: return emptyList()
            val content = original.optJSONObject("content") ?: return emptyList()
            val edited = json.latestEditedJson?.let(::JSONObject)?.optJSONObject("content")?.optJSONObject("m.new_content")
            content.optJSONObject("m.relates_to")?.let { edited?.put("m.relates_to", it) }
            return findIn(
                content = edited ?: content,
                eventId = event.eventId ?: return emptyList(),
                sender = FoundSender(event.sender, event.senderProfile.getDisplayName(), event.senderProfile.getAvatarUrl()),
                timestamp = event.timestamp,
                params = params,
            )
        }

        override fun close() {
            scope.cancel()
            timeline.close()
        }
    }

    private companion object {
        const val PAGE_SIZE = 60

        /** How many pages of messages are read here for one page of results, at most. */
        const val SCAN_PAGES = 10
        val SETTLE_TIME = 150.milliseconds

        /** The homeservers that turned out not to have the search. */
        val serversWithoutSearch: MutableSet<String> = ConcurrentHashMap.newKeySet()
    }
}
