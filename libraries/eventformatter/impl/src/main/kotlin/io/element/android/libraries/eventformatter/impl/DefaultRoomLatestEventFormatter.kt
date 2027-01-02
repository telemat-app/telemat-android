/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.eventformatter.impl

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.DEFAULT_SAFE_LENGTH
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.eventformatter.impl.mode.RenderingMode
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.CallNotifyContent
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.FailedToParseMessageLikeContent
import io.element.android.libraries.matrix.api.timeline.item.event.FailedToParseStateContent
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.GalleryMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.LegacyCallInviteContent
import io.element.android.libraries.matrix.api.timeline.item.event.LiveLocationContent
import io.element.android.libraries.matrix.api.timeline.item.event.LocationMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MembershipChange
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.OtherMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileChangeContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnknownContent
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.matrix.api.telemat.parseSharedPost
import io.element.android.libraries.matrix.ui.messages.toPlainText
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.toolbox.api.strings.StringProvider

@ContributesBinding(SessionScope::class)
class DefaultRoomLatestEventFormatter(
    private val sp: StringProvider,
    private val roomMembershipContentFormatter: RoomMembershipContentFormatter,
    private val profileChangeContentFormatter: ProfileChangeContentFormatter,
    private val stateContentFormatter: StateContentFormatter,
    private val rtcNotificationContentFormatter: RtcNotificationContentFormatter,
    private val permalinkParser: PermalinkParser,
) : RoomLatestEventFormatter {
    override fun format(
        latestEvent: LatestEventValue.Local,
        isDmRoom: Boolean,
    ): CharSequence? = formatContent(
        content = latestEvent.content,
        isDmRoom = isDmRoom,
        isOutgoing = true,
        senderId = latestEvent.senderId,
        senderDisambiguatedDisplayName = latestEvent.senderProfile.getDisambiguatedDisplayName(latestEvent.senderId)
    )

    override fun format(
        latestEvent: LatestEventValue.Remote,
        isDmRoom: Boolean,
    ): CharSequence? = formatContent(
        content = latestEvent.content,
        isDmRoom = isDmRoom,
        isOutgoing = latestEvent.isOwn,
        senderId = latestEvent.senderId,
        senderDisambiguatedDisplayName = latestEvent.senderProfile.getDisambiguatedDisplayName(latestEvent.senderId)
    )

    private fun formatContent(
        content: EventContent,
        isDmRoom: Boolean,
        isOutgoing: Boolean,
        senderId: UserId,
        senderDisambiguatedDisplayName: String
    ): CharSequence? {
        return when (content) {
            is MessageContent -> content.process(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            is RedactedContent -> {
                val message = sp.getString(CommonStrings.common_message_removed)
                message.prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is StickerContent -> {
                content.bestDescription.prefixWith(sp.getString(CommonStrings.common_sticker))
                    .prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is UnableToDecryptContent -> {
                val message = sp.getString(CommonStrings.common_waiting_for_decryption_key)
                message.prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is RoomMembershipContent -> {
                // Like Telegram, joining a chat isn't news: "You joined the room" would hide that the chat has no new message.
                if (isOutgoing && content.change in OWN_JOIN_CHANGES) return null
                roomMembershipContentFormatter.format(content, senderDisambiguatedDisplayName, isOutgoing)
            }
            is ProfileChangeContent -> {
                profileChangeContentFormatter.format(content, senderId, senderDisambiguatedDisplayName, isOutgoing)
            }
            is StateContent -> {
                stateContentFormatter.format(content, senderDisambiguatedDisplayName, isOutgoing, RenderingMode.RoomList)
            }
            is PollContent -> {
                content.question.prefixWith(sp.getString(CommonStrings.common_poll_summary_prefix))
                    .prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is FailedToParseMessageLikeContent, is FailedToParseStateContent, is UnknownContent -> {
                val message = sp.getString(CommonStrings.common_unsupported_event)
                message.prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is LiveLocationContent -> {
                val message = sp.getString(CommonStrings.common_shared_live_location)
                message.prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
            }
            is LegacyCallInviteContent -> sp.getString(CommonStrings.common_unsupported_call)
            is CallNotifyContent -> rtcNotificationContentFormatter.format(content, isDmRoom)
        }?.take(DEFAULT_SAFE_LENGTH)
    }

    private fun MessageContent.process(
        senderDisambiguatedDisplayName: String,
        isDmRoom: Boolean,
        isOutgoing: Boolean
    ): CharSequence {
        val message = when (val messageType: MessageType = type) {
            // Doesn't need a prefix
            is EmoteMessageType -> {
                return "* ${senderDisambiguatedDisplayName.bidiIsolate()} ${messageType.body}"
            }
            is TextMessageType -> {
                callPreview(messageType.body) ?: messageType.toPlainText(permalinkParser)
            }
            is VideoMessageType -> {
                if (messageType.circle) {
                    // Like Telegram: a video message has no meaningful name to show.
                    sp.getString(R.string.common_video_message)
                } else {
                    messageType.captionOr(sp.getString(CommonStrings.common_video))
                }
            }
            is ImageMessageType -> {
                messageType.captionOr(sp.getString(CommonStrings.common_image))
            }
            is StickerMessageType -> {
                messageType.captionOr(sp.getString(CommonStrings.common_sticker))
            }
            is LocationMessageType -> {
                sp.getString(CommonStrings.common_shared_location)
            }
            is FileMessageType -> {
                messageType.toPlainText(permalinkParser).prefixWith(sp.getString(CommonStrings.common_file))
            }
            is AudioMessageType -> {
                messageType.toPlainText(permalinkParser).prefixWith(sp.getString(CommonStrings.common_audio))
            }
            is VoiceMessageType -> {
                messageType.captionOr(sp.getString(CommonStrings.common_voice_message))
            }
            is OtherMessageType -> {
                messageType.body
            }
            is GalleryMessageType -> {
                messageType.body.prefixWith(sp.getString(CommonStrings.common_gallery))
            }
            is NoticeMessageType -> {
                // The bridge's bot says it, but it's about the user's own message.
                if (UNDELIVERED.containsMatchIn(messageType.body)) return "⚠️ Not delivered"
                callPreview(messageType.body) ?: bridgeFailurePreview(messageType.body) ?: messageType.body
            }
        }
        return message.prefixIfNeeded(senderDisambiguatedDisplayName, isDmRoom, isOutgoing)
    }

    /** What it is, and its caption if it has one. Its file name says nothing: "video_document.mp4", "IMG_2041.jpg". */
    private fun MessageTypeWithAttachment.captionOr(kind: String): CharSequence =
        caption?.let(::parseSharedPost)?.preview ?: toPlainText(permalinkParser, "").takeIf { it.isNotEmpty() }?.prefixWith(kind) ?: kind

    /**
     * A short preview for a bridge's notice that some media couldn't be bridged, e.g. "Failed to bridge photo, please
     * view it on the WhatsApp app" -> "Image · not bridged", which says what was sent without the technical part. The
     * caption the bridge adds after it follows: "Image · not bridged · See you there!".
     */
    private fun bridgeFailurePreview(body: String): String? {
        val notice = body.substringBefore("\n\n")
        val failed = BRIDGE_FAILURE.find(notice)
        val pending = if (failed == null) BRIDGE_PENDING.find(notice) else null
        val kind = (failed ?: pending)?.groupValues?.get(1) ?: return null
        val type = when {
            kind.startsWith("photo") || kind.startsWith("image") || kind.startsWith("gif") -> sp.getString(CommonStrings.common_image)
            kind.startsWith("video") -> sp.getString(CommonStrings.common_video)
            kind.startsWith("sticker") -> sp.getString(CommonStrings.common_sticker)
            kind.startsWith("voice") -> sp.getString(CommonStrings.common_voice_message)
            kind.startsWith("audio") -> sp.getString(CommonStrings.common_audio)
            kind.startsWith("file") || kind.startsWith("document") -> sp.getString(CommonStrings.common_file)
            else -> kind.replaceFirstChar { it.uppercase() }
        }
        val state = sp.getString(if (pending != null) R.string.common_requested_from_phone else R.string.common_not_bridged)
        val caption = body.substringAfter("\n\n", "").trim().replace('\n', ' ')
        return listOf(type, state, caption).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /**
     * A bridged call as the chat list shows calls: "Call ended (2 minutes and 5 seconds)" -> "Call · 2:05",
     * "Video call missed" -> "Missed video call", WhatsApp's "Incoming call. Use the WhatsApp app to answer." ->
     * "Incoming call".
     */
    private fun callPreview(body: String): String? {
        val text = body.trim()
        RINGING.matchEntire(text)?.let { return if (it.groupValues[1].isNotEmpty()) "Incoming video call" else "Incoming call" }
        val match = CALL_NOTICE.matchEntire(text) ?: return null
        val (kind, outcome, duration) = match.destructured
        val video = kind == "Video call"
        return when (outcome) {
            "missed" -> if (video) "Missed video call" else "Missed call"
            "rejected" -> if (video) "Declined video call" else "Declined call"
            else -> listOf(if (video) "Video call" else "Call", formatCallDuration(duration)).filter { it.isNotEmpty() }.joinToString(" · ")
        }
    }

    /** "1 hour, 2 minutes and 5 seconds" -> "1:02:05", "48 seconds" -> "0:48". */
    private fun formatCallDuration(text: String): String {
        if (text.isEmpty()) return ""
        var seconds = 0L
        DURATION_PART.findAll(text).forEach { part ->
            val value = part.groupValues[1].toLong()
            seconds += when (part.groupValues[2]) {
                "hour" -> value * 3600
                "minute" -> value * 60
                else -> value
            }
        }
        val hours = seconds / 3600
        val minutes = seconds % 3600 / 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds % 60) else "%d:%02d".format(minutes, seconds % 60)
    }

    private companion object {
        val CALL_NOTICE = Regex("^(Video call|Call) (ended|missed|rejected|disconnected)(?: \\((.+)\\))?$")
        val RINGING = Regex("^Incoming (video )?call\\. Use the WhatsApp app to answer\\.$")
        val DURATION_PART = Regex("(\\d+) (hour|minute|second)")
        val BRIDGE_FAILURE = Regex("^Failed to (?:bridge|download|reupload) ([a-z ]+?)(?:,| after|:| from|\\.|$)")
        val UNDELIVERED = Regex("^\u26a0\ufe0f? Your message (was not|may not have been) bridged: ")
        val BRIDGE_PENDING = Regex("^Old ([a-z ]+?)\\. Media will be requested")
    }

    private fun CharSequence.prefixIfNeeded(
        senderDisambiguatedDisplayName: String,
        isDmRoom: Boolean,
        isOutgoing: Boolean,
    ): CharSequence = if (isDmRoom) {
        this
    } else {
        prefixWith(
            if (isOutgoing) {
                sp.getString(CommonStrings.common_you)
            } else {
                senderDisambiguatedDisplayName.bidiIsolate()
            }
        )
    }
}

private val OWN_JOIN_CHANGES = setOf(MembershipChange.JOINED, MembershipChange.INVITATION_ACCEPTED)
