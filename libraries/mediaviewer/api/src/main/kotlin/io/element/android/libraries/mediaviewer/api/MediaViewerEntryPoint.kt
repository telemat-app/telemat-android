/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2024, 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.api

import android.os.Parcelable
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import io.element.android.libraries.architecture.FeatureEntryPoint
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.timeline.Timeline
import kotlinx.parcelize.Parcelize

interface MediaViewerEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        params: Params,
        callback: Callback,
    ): Node

    /**
     * @param filename the name of whose avatar it is.
     * @param avatarUrl the avatar to start from.
     * @param userId the user it belongs to, or null when it's the room's.
     * @param isInRoom whether the parent node belongs to a room.
     */
    fun createParamsForAvatar(filename: String, avatarUrl: String, userId: UserId? = null, isInRoom: Boolean = true): Params

    interface Callback : Plugin {
        fun onDone()
        fun viewInTimeline(eventId: EventId)
        fun forwardEvent(eventId: EventId)
    }

    sealed interface Params : NodeInputs {
        data class RoomMedia(
            val mode: MediaViewerMode,
            val eventId: EventId?,
            val mediaInfo: MediaInfo,
            val mediaSource: MediaSource,
            val thumbnailSource: MediaSource?,
            val blurHash: String?,
        ) : Params

        data class EventGallery(
            val eventId: EventId?,
            val galleryInfo: GalleryInfo,
            val galleryItems: List<GalleryItemData>,
        ) : Params

        data class Avatar(
            val avatarInfo: AvatarInfo,
            val userId: UserId? = null,
            val isInRoom: Boolean = true,
            val mediaSource: MediaSource,
            val thumbnailSource: MediaSource?,
            val blurHash: String?,
        ) : Params
    }

    sealed interface MediaViewerMode : Parcelable {
        @Parcelize
        data object EventGallery : MediaViewerMode

        @Parcelize
        data class TimelineImagesAndVideos(val timelineMode: Timeline.Mode) : MediaViewerMode

        @Parcelize
        data class TimelineFilesAndAudios(val timelineMode: Timeline.Mode) : MediaViewerMode
    }
}
