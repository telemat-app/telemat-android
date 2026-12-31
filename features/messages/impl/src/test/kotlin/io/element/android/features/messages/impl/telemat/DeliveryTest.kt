/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.fixtures.aMessageEvent
import io.element.android.features.messages.impl.timeline.JumpToUnreadState
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.TimelineItemDebugInfo
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class DeliveryTest {
    private val message = aMessageEvent(eventId = EventId("\$m"))

    private fun notice(text: String, sender: String = "@whatsappbot:s", about: String = "\$m") = aMessageEvent(
        eventId = EventId("\$n"),
        isMine = false,
        content = TimelineItemNoticeContent(body = text, htmlDocument = null, formattedBody = text, isEdited = false),
        inReplyTo = InReplyToDetails.Loading(EventId(about)),
    ).copy(senderId = UserId(sender))

    private val failed = "\u26a0\ufe0f Your message was not bridged: timed out"

    @Test
    fun `a bridge's notice is shown on the message`() {
        val items = listOf<TimelineItem>(notice(failed), message).withDeliveryFailures()
        val shown = items.single() as TimelineItem.Event
        assertThat(shown.eventId).isEqualTo(message.eventId)
        assertThat(shown.deliveryFailure).isEqualTo(DeliveryFailure("WhatsApp", isCertain = true, reason = "timed out", canRetry = true))
    }

    @Test
    fun `nobody else can say so, and a notice about a message that isn't loaded stays`() {
        for (notice in listOf(notice(failed, sender = "@eve:s"), notice("Hello"), notice(failed, about = "\$x"))) {
            val items = listOf<TimelineItem>(notice, message)
            assertThat(items.withDeliveryFailures()).isEqualTo(items)
        }
    }

    @Test
    fun `a message sent again leaves nothing`() {
        val items = listOf<TimelineItem>(notice(failed), message.copy(content = TimelineItemRedactedContent))
        assertThat(items.withDeliveryFailures()).isEmpty()
    }

    @Test
    fun `what a messenger can't have isn't tried again`() {
        assertThat(parseDeliveryFailure("\u26a0\ufe0f Your message was not bridged: unsupported message type", "Signal")?.canRetry).isFalse()
        val unsure = parseDeliveryFailure("\u26a0 Your message may not have been bridged: timeout", "Signal")
        assertThat(unsure?.isCertain).isFalse()
        assertThat(unsure?.canRetry).isTrue()
    }

    @Test
    fun `an edited message is sent again as it is now, still as an answer`() {
        val original = """{"type":"m.room.message","content":{"body":"a","m.relates_to":{"m.in_reply_to":{"event_id":"q"}}}}"""
        val edited = """{"content":{"body":"* b","m.new_content":{"body":"b"},"m.relates_to":{"rel_type":"m.replace"}}}"""
        val (type, content) = copyOf(TimelineItemDebugInfo("", original, edited))!!
        assertThat(type).isEqualTo("m.room.message")
        val json = JSONObject(content)
        assertThat(json.getString("body")).isEqualTo("b")
        assertThat(json.getJSONObject("m.relates_to").has("m.in_reply_to")).isTrue()
        assertThat(copyOf(TimelineItemDebugInfo("", null, null))).isNull()
    }

    @Test
    fun `only messages with words can be translated`() {
        assertThat(isTranslatable("Привіт")).isTrue()
        assertThat(isTranslatable("https://telemat.app 👍 42")).isFalse()
    }

    @Test
    fun `only many missed messages are worth summing up`() {
        val items = List(40) { message }
        assertThat(isWorthCatchingUp(items, JumpToUnreadState.Hidden)).isFalse()
        assertThat(isWorthCatchingUp(items, JumpToUnreadState.InWindow(29))).isFalse()
        assertThat(isWorthCatchingUp(items, JumpToUnreadState.InWindow(30))).isTrue()
        assertThat(isWorthCatchingUp(items.take(15), JumpToUnreadState.OutOfWindow(EventId("\$r")))).isTrue()
    }
}
