/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlin.time.Duration

data class TimelineItemVideoContent(
    override val filename: String,
    override val fileSize: Long?,
    override val caption: String?,
    override val formattedCaption: CharSequence?,
    override val htmlCaption: String? = null,
    override val captionTree: DocumentNode? = null,
    override val isEdited: Boolean,
    val duration: Duration,
    override val mediaSource: MediaSource,
    val thumbnailSource: MediaSource?,
    val aspectRatio: Float?,
    val blurHash: String?,
    val height: Int?,
    val width: Int?,
    val thumbnailWidth: Int?,
    val thumbnailHeight: Int?,
    override val mimeType: String,
    override val formattedFileSize: String,
    override val fileExtension: String,
    // A GIF, which plays muted and in a loop in the timeline, like in Telegram.
    val isGif: Boolean = false,
    // A Telegram video message ("circle"), which plays in a circle in the timeline.
    val isRound: Boolean = false,
    // Its text, carried in the message itself when it was forwarded (`app.telemat.transcript`).
    val sharedTranscript: String? = null,
) : TimelineItemEventContentWithAttachment {
    override val type: String = "TimelineItemImageContent"

    val showCaption = caption != null
}
