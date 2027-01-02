/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import java.util.UUID

/**
 * Photos and videos sent together, each with this mark, for the bridges to make an album of on the messenger
 * (`app.telemat.album`, see docs/FORMAT.md in telemat-server).
 */
data class OutgoingAlbum(
    val images: Int,
    val videos: Int,
    val id: String = UUID.randomUUID().toString(),
) {
    /** The fields added to the message. */
    fun toJson(): String = """{"$KEY":{"id":"$id","images":$images,"videos":$videos}}"""

    companion object {
        const val KEY = "app.telemat.album"

        /** The album of files of these types, or null when there aren't several photos and videos. */
        fun of(mimeTypes: List<String?>): OutgoingAlbum? {
            val items = mimeTypes.filterNotNull().filter(::isInAlbum)
            if (items.size < 2) return null
            val images = items.count { it.startsWith("image/") }
            return OutgoingAlbum(images = images, videos = items.size - images)
        }

        fun isInAlbum(mimeType: String): Boolean = (mimeType.startsWith("image/") && mimeType != "image/gif") || mimeType.startsWith("video/")
    }
}
