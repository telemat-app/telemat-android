/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.viewer

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.ui.media.contentvalidation.DefaultContentValidationState
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.MediaViewerEntryPoint
import io.element.android.libraries.mediaviewer.impl.datasource.MediaGalleryDataSource
import io.element.android.libraries.mediaviewer.impl.model.GroupedMediaItems
import io.element.android.libraries.mediaviewer.impl.model.MediaItem
import io.element.android.libraries.network.HomeserverApi
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder

/**
 * Telemat: the profile picture that was tapped, followed by the ones its owner had before, newest first.
 *
 * Telegram keeps the list and its bridge gives it. For everyone else it's the pictures the room has seen.
 */
class ProfilePhotosDataSource(
    private val params: MediaViewerEntryPoint.Params.Avatar,
    private val sessionId: SessionId,
    /** The room it was opened from, if any. */
    private val roomId: RoomId?,
    private val api: HomeserverApi,
    private val dateFormatter: DateFormatter,
    private val systemClock: SystemClock,
) : MediaGalleryDataSource {
    fun interface Factory {
        fun create(params: MediaViewerEntryPoint.Params.Avatar): MediaGalleryDataSource
    }

    @ContributesBinding(RoomScope::class)
    class DefaultFactory(
        private val room: JoinedRoom,
        private val api: HomeserverApi,
        private val dateFormatter: DateFormatter,
        private val systemClock: SystemClock,
    ) : Factory {
        override fun create(params: MediaViewerEntryPoint.Params.Avatar) =
            ProfilePhotosDataSource(params, room.sessionId, room.roomId, api, dateFormatter, systemClock)
    }

    private data class Photo(val url: String, val date: Long?, val isCurrent: Boolean = false)

    private val loading = Mutex()
    private var isStarted = false
    private var photos = emptyList<Photo>()

    /** Where the next part of Telegram's list starts, null when there is none. */
    private var nextOffset: Int? = null

    private val items = MutableStateFlow<AsyncData<GroupedMediaItems>>(AsyncData.Success(toItems()))

    override val isReady = true
    override fun groupedMediaItemsFlow() = items
    override fun getLastData() = items.value
    override suspend fun deleteItem(eventId: EventId) = Unit

    override fun start(coroutineScope: CoroutineScope) {
        if (isStarted) return
        isStarted = true
        coroutineScope.launch {
            loading.withLock {
                val isLoaded = canBeOnTelegram() && attempt { loadFromTelegram(offset = 0) }
                if (!isLoaded) attempt { photos = loadFromRoom() }
                items.value = AsyncData.Success(toItems())
            }
        }
    }

    override suspend fun loadMore(direction: Timeline.PaginationDirection) {
        loading.withLock {
            val offset = nextOffset ?: return
            if (!attempt { loadFromTelegram(offset) }) nextOffset = null
            items.value = AsyncData.Success(toItems())
        }
    }

    private suspend fun attempt(load: suspend () -> Unit): Boolean = try {
        load()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.d(e, "No list of profile pictures")
        false
    }

    /** Only the bridge knows if a room is a Telegram chat, so it's asked about all of them. */
    private fun canBeOnTelegram() = params.userId?.value?.startsWith(TELEGRAM_USER_PREFIX) ?: true

    private suspend fun loadFromTelegram(offset: Int) {
        val whose = params.userId?.let { "user=" + it.value.encoded() } ?: ("room=" + roomId?.value.orEmpty().encoded())
        val answer = api.get(
            sessionId = sessionId,
            path = "/_synapse/client/telemat/bridge",
            query = mapOf(
                "bridge" to "telegram",
                "path" to "/v3/seva/profile-photos?$whose&offset=$offset&limit=$PAGE_SIZE",
            ),
        )
        val page = answer.optJSONArray("photos").objects().map {
            Photo(it.getString("mxc"), it.optLong("date").takeIf { date -> date > 0 }?.times(1000), it.optBoolean("current"))
        }
        photos = photos + page
        nextOffset = (offset + page.size).takeIf { page.isNotEmpty() && it < answer.optInt("total") }
    }

    private suspend fun loadFromRoom(): List<Photo> {
        val roomId = roomId ?: return emptyList()
        val userId = params.userId
        val filter = JSONObject()
            .put("types", JSONArray(listOf(if (userId == null) "m.room.avatar" else "m.room.member")))
        if (userId != null) filter.put("senders", JSONArray(listOf(userId.value)))
        // By picture, as every change of the name repeats it. The oldest date is when it was set.
        val dates = LinkedHashMap<String, Long>()
        var from: String? = null
        for (attempt in 1..MAX_ROOM_PAGES) {
            val page = api.get(
                sessionId = sessionId,
                path = "/_matrix/client/v3/rooms/${roomId.value.encoded()}/messages",
                query = mapOf("dir" to "b", "limit" to ROOM_PAGE_SIZE, "filter" to filter, "from" to from),
            )
            page.optJSONArray("chunk").objects()
                .filter { userId == null || it.optString("state_key") == userId.value }
                .forEach { event ->
                    val url = event.optJSONObject("content")?.optString(if (userId == null) "url" else "avatar_url").orEmpty()
                    if (url.startsWith("mxc://")) dates[url] = event.optLong("origin_server_ts")
                }
            from = page.optString("end").ifEmpty { null } ?: break
        }
        return dates.map { (url, date) -> Photo(url, date) }.sortedByDescending { it.date }
    }

    private fun toItems(): GroupedMediaItems {
        val currentUrl = params.mediaSource.safeUrl
        // Telegram's copy of the current picture has another address than the one in the profile.
        val (current, others) = photos.partition { it.isCurrent || it.url == currentUrl }
        val all = listOf(Photo(currentUrl, current.firstOrNull()?.date)) + others.distinctBy { it.url }
        val more = nextOffset?.let {
            MediaItem.LoadingIndicator(UniqueId("more"), Timeline.PaginationDirection.BACKWARDS, systemClock.epochMillis())
        }
        return GroupedMediaItems(
            imageAndVideoItems = (all.map { it.toItem() } + listOfNotNull(more)).toImmutableList(),
            fileItems = persistentListOf(),
        )
    }

    private fun Photo.toItem() = MediaItem.Image(
        id = UniqueId(url),
        eventId = null,
        mediaInfo = MediaInfo(
            filename = params.avatarInfo.filename,
            caption = null,
            htmlCaption = null,
            mimeType = MimeTypes.Images,
            fileSize = null,
            formattedFileSize = "",
            fileExtension = "",
            senderId = null,
            senderName = params.avatarInfo.filename,
            senderAvatar = null,
            dateSent = date?.let { dateFormatter.format(it, mode = DateFormatterMode.Day) }.orEmpty(),
            dateSentFull = null,
            waveform = null,
            duration = null,
        ),
        mediaSource = if (url == params.mediaSource.safeUrl) params.mediaSource else MediaSource(url = url),
        thumbnailSource = params.thumbnailSource.takeIf { url == params.mediaSource.safeUrl },
        blurHash = params.blurHash.takeIf { url == params.mediaSource.safeUrl },
        validationState = DefaultContentValidationState(),
    )

    private fun String.encoded() = URLEncoder.encode(this, "UTF-8")

    private fun JSONArray?.objects(): List<JSONObject> =
        this?.let { array -> (0 until array.length()).mapNotNull(array::optJSONObject) }.orEmpty()

    private companion object {
        const val TELEGRAM_USER_PREFIX = "@telegram_"
        const val PAGE_SIZE = 10
        const val ROOM_PAGE_SIZE = 100
        const val MAX_ROOM_PAGES = 5
    }
}
