/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharedPostTest {
    private val reel = "https://www.instagram.com/reel/C4qbNJfN68N/?id=332"
    private val story = "https://www.instagram.com/stories/anna/406419"
    private val post = "https://www.instagram.com/p/C3I8j4KvF4i/"

    @Test
    fun `a reel with nothing but its link`() {
        val shared = parseSharedPost("[$reel]($reel)")
        assertThat(shared).isEqualTo(SharedPost(SharedPost.Kind.Reel, "Instagram", reel))
        assertThat(shared?.preview).isEqualTo("🎬 Reel")
    }

    @Test
    fun `a post's title and text`() {
        val shared = parseSharedPost("**anna.berg**\n@seva_hul\n<$post>")
        assertThat(shared).isEqualTo(SharedPost(SharedPost.Kind.Post, "Instagram", post, title = "anna.berg", text = "@seva_hul"))
        assertThat(shared?.preview).isEqualTo("📷 Post · anna.berg")
    }

    @Test
    fun `what a story was for`() {
        val shared = parseSharedPost("> Replied to @anna's story\n\n[$story]($story)")
        assertThat(shared?.kind).isEqualTo(SharedPost.Kind.Story)
        assertThat(shared?.preview).isEqualTo("📷 Replied to @anna's story")
    }

    @Test
    fun `an event on Facebook`() {
        val url = "https://www.facebook.com/events/1901377254369224/?ti=ls"
        assertThat(parseSharedPost("$url\n\nA dance\n$url")).isEqualTo(SharedPost(SharedPost.Kind.Event, "Facebook", url, text = "A dance"))
    }

    @Test
    fun `other captions are left alone`() {
        assertThat(parseSharedPost("Look at $post please")).isNull()
        assertThat(parseSharedPost("[https://example.org/reel/1](https://example.org/reel/1)")).isNull()
        assertThat(parseSharedPost("A photo")).isNull()
    }
}
