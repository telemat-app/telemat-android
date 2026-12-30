/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.scheduled

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.scheduled.RustScheduledMessagesService.Companion.withBody
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RustScheduledMessagesServiceTest {
    private val formatted = JSONObject(
        """{"msgtype":"m.text","body":"a **b**","format":"org.matrix.custom.html","formatted_body":"a <b>b</b>",""" +
            """"m.relates_to":{"m.in_reply_to":{"event_id":"${'$'}1"}}}"""
    )

    @Test
    fun `lists messages soonest first, encrypted ones without a text`() {
        val listing = JSONObject(
            """{"delayed_events":[
                {"delay_id":"1","room_id":"!a:s","type":"m.room.message","content":$formatted,"running_since":1000,"delay":5000},
                {"delay_id":"2","room_id":"!b:s","type":"m.room.encrypted","content":{"algorithm":"x"},"running_since":1000,"delay":2000},
                {"delay_id":"3","room_id":"!b:s","type":"m.call.member","state_key":"","content":{},"running_since":1000,"delay":1000}
            ]}"""
        )
        val messages = RustScheduledMessagesService.parse(listing)
        assertThat(messages.map { Triple(it.delayId, it.body, it.sendAtMillis) })
            .containsExactly(Triple("2", null, 3000L), Triple("1", "a **b**", 6000L)).inOrder()
        assertThat(RustScheduledMessagesService.parseContents(listing).keys).containsExactly("1")
    }

    @Test
    fun `another time keeps the formatting and the reply, another text only the reply`() {
        assertThat(formatted.withBody("a **b**").getString("formatted_body")).isEqualTo("a <b>b</b>")
        val changed = formatted.withBody("c")
        assertThat(changed.getString("body")).isEqualTo("c")
        assertThat(changed.has("formatted_body")).isFalse()
        assertThat(changed.has("format")).isFalse()
        assertThat(changed.has("m.relates_to")).isTrue()
        assertThat(formatted.has("formatted_body")).isTrue()
    }

    @Test
    fun `formats markdown, and leaves plain text alone`() {
        val html = RustScheduledMessagesService.Companion::markdownToHtml
        assertThat(html("Bring the **tickets**")).isEqualTo("Bring the <strong>tickets</strong>")
        assertThat(html("~~old~~ `code`")).isEqualTo("<del>old</del> <code>code</code>")
        assertThat(html("- a\n- b")).isEqualTo("<ul>\n<li>a</li>\n<li>b</li>\n</ul>")
        assertThat(html("**a**\n\nb")).isEqualTo("<p><strong>a</strong></p>\n<p>b</p>")
        assertThat(html("1 < 2 & snake_case_name")).isNull()
        assertThat(formatted.withBody("*c*").getString("formatted_body")).isEqualTo("<em>c</em>")
    }

    @Test
    fun `reads the texts older versions kept`() {
        val stored = RustScheduledMessagesService.parseStored(JSONObject("""{"1":"old","2":$formatted}"""))
        assertThat(stored.getValue("1").getString("body")).isEqualTo("old")
        assertThat(stored.getValue("1").getString("msgtype")).isEqualTo("m.text")
        assertThat(stored.getValue("2").has("formatted_body")).isTrue()
    }
}
