/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class OutgoingAlbumTest {
    @Test
    fun `several photos and videos make an album, without the other files`() {
        val album = OutgoingAlbum.of(listOf("image/jpeg", "application/pdf", "video/mp4", "image/gif", "image/png", null))!!
        assertThat(album.images).isEqualTo(2)
        assertThat(album.videos).isEqualTo(1)
        assertThat(album.copy(id = "a").toJson()).isEqualTo("""{"app.telemat.album":{"id":"a","images":2,"videos":1}}""")
    }

    @Test
    fun `one photo isn't an album`() {
        assertThat(OutgoingAlbum.of(listOf("image/jpeg", "application/pdf"))).isNull()
    }
}
