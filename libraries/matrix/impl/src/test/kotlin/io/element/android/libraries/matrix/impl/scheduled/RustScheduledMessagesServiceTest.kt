/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.scheduled

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.scheduled.ScheduledFile
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.impl.scheduled.RustScheduledMessagesService.Companion.grouped
import io.element.android.libraries.matrix.impl.scheduled.RustScheduledMessagesService.Companion.mediaUris
import io.element.android.libraries.matrix.impl.scheduled.RustScheduledMessagesService.Companion.toScheduledMessage
import io.element.android.libraries.matrix.impl.scheduled.RustScheduledMessagesService.Companion.with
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
        val messages = grouped(RustScheduledMessagesService.parse(listing)).map { it.toScheduledMessage() }
        assertThat(messages.map { Triple(it.delayId, it.body, it.sendAtMillis) })
            .containsExactly(Triple("2", null, 3000L), Triple("1", "a **b**", 6000L)).inOrder()
    }

    private fun photo(name: String, group: String, delay: Int) = """{"delay_id":"$name","room_id":"!a:s","type":"m.room.message","running_since":0,"delay":$delay,
        "content":{"msgtype":"m.image","body":"$name","url":"mxc://s/$name","info":{"thumbnail_url":"mxc://s/$name-small"},"app.telemat.scheduled":{"group":"$group"}}}"""

    @Test
    fun `photos scheduled together are one message`() {
        val listing = JSONObject("""{"delayed_events":[${photo("b", "g", 2)},${photo("c", "h", 3)},${photo("a", "g", 1)}]}""")
        val messages = grouped(RustScheduledMessagesService.parse(listing)).map { it.toScheduledMessage() }
        assertThat(messages.map { message -> message.files.map { it.name } }).containsExactly(listOf("a", "b"), listOf("c")).inOrder()
        assertThat(messages.first().delayId).isEqualTo("a")
        assertThat(messages.first().body).isEmpty()
        assertThat(messages.first().files.first().kind).isEqualTo(ScheduledFile.Kind.Photo)
        assertThat(messages.first().files.first().preview?.safeUrl).isEqualTo("mxc://s/a-small")
    }

    @Test
    fun `a file keeps its name when its caption changes`() {
        val content = JSONObject(photo("a", "g", 1)).getJSONObject("content")
        assertThat(content.mediaUris()).containsExactly("mxc://s/a", "mxc://s/a-small")
        val captioned = content.withBody("Hi *you*")
        assertThat(captioned.getString("filename")).isEqualTo("a")
        assertThat(captioned.getString("formatted_body")).isEqualTo("Hi <em>you</em>")
        val without = captioned.withBody("")
        assertThat(without.getString("body")).isEqualTo("a")
        assertThat(without.has("filename")).isFalse()
        assertThat(without.has("formatted_body")).isFalse()
    }

    @Test
    fun `a message keeps its reply and its thread`() {
        val content = JSONObject("""{"msgtype":"m.text","body":"a"}""")
        assertThat(content.with(ScheduledRelation())).isSameInstanceAs(content)
        val reply = content.with(ScheduledRelation(inReplyTo = EventId("\$1"), inReplyToSender = UserId("@a:s")))
        assertThat(reply.getJSONObject("m.relates_to").toString()).isEqualTo("""{"m.in_reply_to":{"event_id":"$1"}}""")
        assertThat(reply.getJSONObject("m.mentions").getJSONArray("user_ids").getString(0)).isEqualTo("@a:s")
        val inThread = content.with(ScheduledRelation(threadRoot = ThreadId("\$2"))).getJSONObject("m.relates_to")
        assertThat(inThread.getString("rel_type")).isEqualTo("m.thread")
        assertThat(inThread.getString("event_id")).isEqualTo("\$2")
        assertThat(inThread.getBoolean("is_falling_back")).isTrue()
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
