/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.libraries.androidutils.diff.DiffCacheUpdater
import io.element.android.libraries.androidutils.diff.MutableListDiffCache
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.draft.DraftSync
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.roomlist.updateVisibleRange
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val PAGE_SIZE = 20
private const val EXTENDED_VISIBILITY_RANGE_SIZE = 40
private const val SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS = 300L
private const val PAGINATION_THRESHOLD = 3 * PAGE_SIZE

// Large enough to hold every archived room, so the "Archived chats" row can count the unread ones.
private const val ARCHIVED_PAGE_SIZE = 1000

// Large enough to hold every favourite room, so they can all be pinned above the other rooms.
private const val PINNED_PAGE_SIZE = 1000

// Telemat: how long "typing…" stays in the chat list without news from the server, and at least how long where the
// server repeats "typing" while someone types.
private val TYPING_TIMEOUT = 30.seconds
private val TYPING_REPEAT_TIMEOUT_MIN = 8.seconds

@Inject
@SingleIn(SessionScope::class)
class RoomListDataSource(
    private val roomListService: RoomListService,
    private val roomListRoomSummaryFactory: RoomListRoomSummaryFactory,
    private val coroutineDispatchers: CoroutineDispatchers,
    private val notificationSettingsService: NotificationSettingsService,
    @SessionCoroutineScope
    private val sessionCoroutineScope: CoroutineScope,
    private val dateTimeObserver: DateTimeObserver,
    private val analyticsService: AnalyticsService,
    private val matrixClient: MatrixClient,
    private val draftSync: DraftSync,
) {
    init {
        observeNotificationSettings()
        observeDateTimeChanges()
    }

    private val roomList = roomListService.createRoomList(
        pageSize = PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    private val archivedRoomList = roomListService.createRoomList(
        pageSize = ARCHIVED_PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    private val pinnedRoomList = roomListService.createRoomList(
        pageSize = PINNED_PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    // The chats of this tab with something unsent, wherever they are in the list, which is loaded in parts.
    private val draftedRoomList = roomListService.createRoomList(
        pageSize = PINNED_PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope
    )
    private val draftedSummariesFlow = MutableStateFlow<List<RoomListRoomSummary>>(emptyList())
    private val currentFilter = MutableStateFlow<RoomListFilter>(RoomListFilter.None)
    private val _roomSummariesFlow = MutableSharedFlow<ImmutableList<RoomListRoomSummary>>(replay = 1)
    private val pinnedSummariesFlow = MutableStateFlow<List<RoomListRoomSummary>>(emptyList())
    private val isPinningFavorites = MutableStateFlow(false)

    // Telemat: who is typing in the rooms on screen, which are the only ones followed.
    private val typingByRoom = MutableStateFlow<Map<RoomId, String>>(emptyMap())
    private val typingJobs = mutableMapOf<RoomId, Job>()

    private val lock = Mutex()
    private val diffCache = MutableListDiffCache<RoomListRoomSummary>()
    private val diffCacheUpdater = DiffCacheUpdater<RoomSummary, RoomListRoomSummary>(diffCache = diffCache, detectMoves = true) { old, new ->
        old?.roomId == new?.roomId
    }

    /**
     * The rooms to display, with the favourites first when they are pinned, like pinned chats in Telegram.
     */
    val roomSummariesFlow: Flow<ImmutableList<RoomListRoomSummary>> = combine(
        _roomSummariesFlow,
        pinnedSummariesFlow,
        isPinningFavorites,
        typingByRoom,
        combine(draftSync.unsent, draftedSummariesFlow, ::Pair),
    ) { rooms, pinnedRooms, isPinningFavorites, typing, (drafts, drafted) ->
        val withoutDrafts = if (isPinningFavorites && pinnedRooms.isNotEmpty()) {
            // A room can briefly be in both lists while the filters are being updated.
            (pinnedRooms + rooms).distinctBy { it.roomId }.toImmutableList()
        } else {
            rooms
        }
        val shown = if (drafts.isEmpty()) {
            withoutDrafts
        } else {
            withoutDrafts.withDrafts(
                drafts = drafts,
                drafted = drafted,
                isPinned = { isPinningFavorites && it.isFavorite },
                formatTime = roomListRoomSummaryFactory::formatTime,
            ).toImmutableList()
        }
        if (typing.isEmpty() && shown.none { it.typing != null }) {
            shown
        } else {
            shown.map { room -> if (room.typing == typing[room.roomId]) room else room.copy(typing = typing[room.roomId]) }.toImmutableList()
        }
    }
        // What changed may not be for the list, such as the favourites while they aren't pinned.
        .distinctUntilChanged { old, new -> old === new }

    val loadingState = roomList.loadingState

    /**
     * The rooms tagged as low priority, which is how archived chats are stored.
     */
    val archivedRoomsFlow: Flow<List<RoomSummary>> = archivedRoomList.summaries

    /**
     * @param inboxFilter the filter of the selected inbox, null when it has every room.
     */
    suspend fun updateArchivedRoomsFilter(inboxFilter: RoomListFilter?) {
        archivedRoomList.updateFilter(RoomListFilter.All(listOfNotNull(inboxFilter) + RoomListFilter.LowPriority))
    }

    /** A room as a row of the list. */
    fun toListSummary(room: RoomSummary): RoomListRoomSummary = roomListRoomSummaryFactory.create(room)

    /** The first rows of a list, as it's shown. */
    fun toListSummaries(rooms: List<RoomSummary>, size: Int, pinFavorites: Boolean): List<RoomListRoomSummary> {
        val drafts = draftSync.unsent.value
        val first = rooms.take(size).map(::toListSummary)
        if (drafts.isEmpty()) return first
        return first.withDrafts(
            drafts = drafts,
            drafted = rooms.filter { it.roomId in drafts }.map(::toListSummary),
            isPinned = { pinFavorites && it.isFavorite },
            formatTime = roomListRoomSummaryFactory::formatTime,
        )
    }

    fun launchIn(coroutineScope: CoroutineScope): Job = coroutineScope.launch {
        roomList
            .summaries
            .onEach { roomSummaries ->
                replaceWith(roomSummaries)
            }
            .launchIn(this)
        pinnedRoomList
            .summaries
            .onEach { roomSummaries ->
                pinnedSummariesFlow.value = withContext(coroutineDispatchers.computation) {
                    roomSummaries.map(roomListRoomSummaryFactory::create)
                }
            }
            .launchIn(this)
        draftedRoomList
            .summaries
            .onEach { roomSummaries ->
                draftedSummariesFlow.value = withContext(coroutineDispatchers.computation) {
                    roomSummaries.map(roomListRoomSummaryFactory::create)
                }
            }
            .launchIn(this)
        combine(currentFilter, draftSync.unsent.map { it.keys }.distinctUntilChanged()) { filter, drafted ->
            draftedRoomList.updateFilter(
                if (drafted.isEmpty()) RoomListFilter.None else RoomListFilter.All(listOf(filter, RoomListFilter.Identifiers(drafted.toList())))
            )
        }.launchIn(this)
    }

    /**
     * @param pinFavorites whether the favourite rooms matching [filter] should be displayed above the other ones.
     */
    suspend fun updateFilter(filter: RoomListFilter, pinFavorites: Boolean = false) {
        if (pinFavorites) {
            pinnedRoomList.updateFilter(RoomListFilter.All(listOf(filter, RoomListFilter.Favorite)))
            roomList.updateFilter(RoomListFilter.All(listOf(filter, RoomListFilter.NonFavorite)))
        } else {
            pinnedRoomList.updateFilter(RoomListFilter.None)
            roomList.updateFilter(filter)
        }
        isPinningFavorites.value = pinFavorites
        currentFilter.value = filter
    }

    suspend fun updateVisibleRange(visibleRange: IntRange) = coroutineScope {
        launch {
            roomList.updateVisibleRange(visibleRange, PAGINATION_THRESHOLD)
        }
        launch {
            subscribeToVisibleRoomsIfNeeded(visibleRange)
        }
    }

    private var currentSubscribeToVisibleRoomsJob: Job? = null
    private fun CoroutineScope.subscribeToVisibleRoomsIfNeeded(range: IntRange) {
        currentSubscribeToVisibleRoomsJob?.cancel()
        currentSubscribeToVisibleRoomsJob = launch {
            // Debounce the subscription to avoid subscribing to too many rooms
            delay(SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE_IN_MILLIS)

            if (range.isEmpty()) return@launch
            val currentRoomList = roomSummariesFlow.first()
            // Use extended range to 'prefetch' the next rooms info
            val midExtendedRangeSize = EXTENDED_VISIBILITY_RANGE_SIZE / 2
            val extendedRange = range.first until range.last + midExtendedRangeSize
            val roomIds = extendedRange.mapNotNull { index ->
                currentRoomList.getOrNull(index)?.roomId
            }
            roomListService.subscribeToVisibleRooms(roomIds)
            followTyping(roomIds.toSet(), currentRoomList)
        }
    }

    /** Follows who is typing in [roomIds], and stops following the rooms no longer on screen. */
    private fun followTyping(roomIds: Set<RoomId>, rooms: List<RoomListRoomSummary>) = synchronized(typingJobs) {
        (typingJobs.keys - roomIds).forEach { roomId ->
            typingJobs.remove(roomId)?.cancel()
            typingByRoom.update { it - roomId }
        }
        val isDm = rooms.associate { it.roomId to it.isDm }
        (roomIds - typingJobs.keys).forEach { roomId ->
            typingJobs[roomId] = sessionCoroutineScope.launch {
                // When the last "typing" for the room came, and how often it has come again while someone kept typing.
                var lastTypingAt: TimeMark? = null
                var repeatInterval: Duration? = null
                matrixClient.typingNamesFlow(roomId).collectLatest { names ->
                    val text = when {
                        names.isEmpty() -> null
                        isDm[roomId] == true -> "typing…"
                        names.size == 1 -> "${names[0]} is typing…"
                        names.size == 2 -> "${names[0]} and ${names[1]} are typing…"
                        else -> "${names.size} people are typing…"
                    }
                    typingByRoom.update { if (text == null) it - roomId else it + (roomId to text) }
                    // The "stopped typing" update can be missed, e.g. while the app was in the background and its sync
                    // started over, which left "typing…" on for good. Where the server passes on "typing" again while
                    // someone keeps typing (ours does, see typing_repeat.py), "typing…" goes out a little after the
                    // repeats stop, like on Telegram; elsewhere after the 30 s timeout apps send typing with.
                    if (text == null) {
                        lastTypingAt = null
                    } else {
                        lastTypingAt?.elapsedNow()?.takeIf { it < TYPING_TIMEOUT }?.let { repeatInterval = it }
                        lastTypingAt = TimeSource.Monotonic.markNow()
                        delay(repeatInterval?.let { (it * 2.5).coerceIn(TYPING_REPEAT_TIMEOUT_MIN, TYPING_TIMEOUT) } ?: TYPING_TIMEOUT)
                        typingByRoom.update { it - roomId }
                    }
                }
            }
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeNotificationSettings() {
        notificationSettingsService.notificationSettingsChangeFlow
            .debounce(0.5.seconds)
            .onEach {
                roomList.rebuildSummaries()
                pinnedRoomList.rebuildSummaries()
            }
            .launchIn(sessionCoroutineScope)
    }

    private fun observeDateTimeChanges() {
        dateTimeObserver.changes
            .onEach { event ->
                when (event) {
                    is DateTimeObserver.Event.TimeZoneChanged -> rebuildAllRoomSummaries()
                    is DateTimeObserver.Event.DateChanged -> rebuildAllRoomSummaries()
                }
                pinnedRoomList.rebuildSummaries()
            }
            .launchIn(sessionCoroutineScope)
    }

    private suspend fun replaceWith(roomSummaries: List<RoomSummary>) = withContext(coroutineDispatchers.computation) {
        lock.withLock {
            diffCacheUpdater.updateWith(roomSummaries)
            buildAndEmitAllRooms(roomSummaries)
        }
    }

    private suspend fun buildAndEmitAllRooms(roomSummaries: List<RoomSummary>, useCache: Boolean = true) {
        // Used to detect duplicates in the room list summaries - see comment below
        data class CacheResult(val index: Int, val fromCache: Boolean)

        val cachingResults = mutableMapOf<RoomId, MutableList<CacheResult>>()

        val roomListRoomSummaries = diffCache.indices().mapNotNull { index ->
            if (useCache) {
                diffCache.get(index)?.let { cachedItem ->
                    // Add the cached item to the caching results
                    val pairs = cachingResults.getOrDefault(cachedItem.roomId, mutableListOf())
                    pairs.add(CacheResult(index, fromCache = true))
                    cachingResults[cachedItem.roomId] = pairs
                    cachedItem
                } ?: run {
                    roomSummaries.getOrNull(index)?.roomId?.let {
                        // Add the non-cached item to the caching results
                        val pairs = cachingResults.getOrDefault(it, mutableListOf())
                        pairs.add(CacheResult(index, fromCache = false))
                        cachingResults[it] = pairs
                    }
                    buildAndCacheItem(roomSummaries, index)
                }
            } else {
                roomSummaries.getOrNull(index)?.roomId?.let {
                    // Add the non-cached item to the caching results
                    val pairs = cachingResults.getOrDefault(it, mutableListOf())
                    pairs.add(CacheResult(index, fromCache = false))
                    cachingResults[it] = pairs
                }
                buildAndCacheItem(roomSummaries, index)
            }
        }

        // TODO remove once https://github.com/element-hq/element-x-android/issues/5031 has been confirmed as fixed
        val duplicates = cachingResults.filter { (_, operations) -> operations.size > 1 }
        if (duplicates.isNotEmpty()) {
            analyticsService.trackError(
                IllegalStateException(
                    "Found duplicates in room summaries after a local UI update: $duplicates. " +
                        "This could be a race condition/caching issue of some kind"
                )
            )

            // Remove duplicates before emitting the new values
            _roomSummariesFlow.emit(roomListRoomSummaries.distinctBy { it.roomId }.toImmutableList())
        } else {
            _roomSummariesFlow.emit(roomListRoomSummaries.toImmutableList())
        }
    }

    private fun buildAndCacheItem(roomSummaries: List<RoomSummary>, index: Int): RoomListRoomSummary? {
        val roomListSummary = roomSummaries.getOrNull(index)?.let { roomListRoomSummaryFactory.create(it) }
        diffCache[index] = roomListSummary
        return roomListSummary
    }

    private suspend fun rebuildAllRoomSummaries() {
        lock.withLock {
            roomList.summaries.replayCache.firstOrNull()?.let { roomSummaries ->
                diffCacheUpdater.updateWith(roomSummaries)
                buildAndEmitAllRooms(roomSummaries, useCache = false)
            }
        }
    }
}
