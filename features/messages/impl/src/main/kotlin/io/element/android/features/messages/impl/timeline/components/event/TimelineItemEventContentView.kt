/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import android.text.SpannedString
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.timeline.LocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.components.event.autoplay.AutoplayVideoState
import io.element.android.features.messages.impl.timeline.di.LocalTimelineItemPresenterFactories
import io.element.android.features.messages.impl.timeline.di.rememberPresenter
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAttachmentsContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemAudioContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEncryptedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemGalleryContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemImageContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLegacyCallInviteContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLocationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemPollContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStickerContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemUnknownContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVoiceContent
import io.element.android.features.messages.impl.timeline.model.event.captionOrNull
import io.element.android.features.messages.impl.timeline.model.event.captionTreeOrNull
import io.element.android.features.messages.impl.timeline.model.event.ensureActiveLiveLocation
import io.element.android.features.messages.impl.timeline.model.event.formattedCaptionOrNull
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionEvent
import io.element.android.features.messages.impl.timeline.protection.TimelineProtectionState
import io.element.android.features.messages.impl.voicemessages.transcription.LocalVoiceTranscriber
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.features.messages.impl.voicemessages.transcription.LocalVoiceTranscriptions
import io.element.android.features.messages.impl.voicemessages.transcription.Transcription
import io.element.android.features.messages.impl.voicemessages.transcription.VoiceTranscriptionView
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.components.EqualWidthColumn
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.ui.HtmlMessageContent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationState
import io.element.android.libraries.matrix.ui.media.contentvalidation.InvalidContentView
import io.element.android.libraries.matrix.api.telemat.SharedPost
import io.element.android.libraries.matrix.api.telemat.parseSharedPost
import io.element.android.libraries.matrix.ui.media.contentvalidation.NotFoundContentView
import io.element.android.libraries.matrix.ui.media.contentvalidation.collectOverallState
import io.element.android.libraries.matrix.ui.media.contentvalidation.rememberEventContentValidationState
import io.element.android.libraries.textcomposer.ElementRichTextEditorStyle
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayout
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayoutData
import io.element.android.libraries.voiceplayer.api.VoiceMessageState
import io.element.android.wysiwyg.compose.EditorStyledText
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextContent
import io.element.android.wysiwyg.link.Link

@Composable
fun TimelineItemEventContentView(
    eventId: EventId?,
    content: TimelineItemEventContent,
    onContentClick: (() -> Unit)?,
    onGalleryItemClick: ((Int) -> Unit),
    timelineProtectionState: TimelineProtectionState,
    onLongClick: (() -> Unit)?,
    onLinkClick: (Link) -> Unit,
    onLinkLongClick: (Link) -> Unit,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
    modifier: Modifier = Modifier,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit = {},
) {
    val hideMediaContent = remember(eventId, timelineProtectionState.protectionState) {
        timelineProtectionState.hideMediaContent(eventId)
    }

    val onShowContentClick = remember(timelineProtectionState.eventSink) {
        {
            timelineProtectionState.eventSink(TimelineProtectionEvent.ShowContent(eventId))
        }
    }

    val contentValidationState = rememberEventContentValidationState(eventId = eventId, needsValidation = content.isMedia)
    val overallValidationState by contentValidationState.collectOverallState()
    val needsContentValidationPerItem = remember(content) { content is TimelineItemGalleryContent || content is TimelineItemAttachmentsContent }

    if (eventId != null) {
        ValidateMediaHelper(eventId, content, contentValidationState, eventSink)
    }

    val caption = content.captionOrNull()
    val showCaption = caption != null && content !is TimelineItemStickerContent && content !is TimelineItemVoiceContent
    // If a caption is added, it will be used to get the free space for the overlay, so we don't need to add onContentLayoutChange to the actual content
    val calculatedOnContentLayoutChange = remember(onContentLayoutChange, showCaption) {
        if (showCaption) {
            {}
        } else {
            onContentLayoutChange
        }
    }

    // Telemat: a reel or a post shared on Instagram is a card that opens it, rather than a photo with a link for a caption.
    val sharedPost = remember(caption) {
        caption?.takeIf { content is TimelineItemImageContent || content is TimelineItemVideoContent }?.let(::parseSharedPost)
    }
    val openSharedPost = sharedPost?.let { { onLinkClick(Link(it.url)) } }

    val displayInvalidContent = overallValidationState.isInvalid() && !needsContentValidationPerItem
    val displayContentNotFound = overallValidationState.hasUnrecoverableError() && !needsContentValidationPerItem
    EqualWidthColumn(modifier = modifier) {
        if (displayInvalidContent) {
            InvalidContentView(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                onTextLayout = ContentAvoidingLayout.measureLastTextLine(
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                    // Icon + horizontal paddings
                    extraWidth = 24.dp + 20.dp,
                )
            )
        } else if (displayContentNotFound) {
            NotFoundContentView(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                onTextLayout = ContentAvoidingLayout.measureLastTextLine(
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                    // Icon + horizontal paddings
                    extraWidth = 24.dp + 20.dp,
                )
            )
        } else {
            val presenterFactories = LocalTimelineItemPresenterFactories.current
            when (content) {
                is TimelineItemEncryptedContent -> TimelineItemEncryptedView(
                    content = content,
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                )
                is TimelineItemRedactedContent -> TimelineItemRedactedView(
                    content = content,
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                )
                is TimelineItemNoticeContent if content.call != null -> TimelineItemCallView(call = content.call)
                is TimelineItemNoticeContent if content.notBridged != null -> TimelineItemNotBridgedView(
                    failure = content.notBridged,
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                )
                is TimelineItemTextContent if callTranscript(content.body) != null -> TimelineItemCallTranscriptView(
                    transcript = remember(content.body) { callTranscript(content.body)!! },
                    eventId = eventId,
                )
                is TimelineItemTextContent if autoTranscriptText(content.body) != null -> TimelineItemAutoTranscriptView(
                    text = autoTranscriptText(content.body).orEmpty(),
                )
                is TimelineItemTextBasedContent -> TimelineItemTextView(
                    content = content,
                    onLinkClick = onLinkClick,
                    onLinkLongClick = onLinkLongClick,
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                )
                is TimelineItemUnknownContent -> TimelineItemUnknownView(
                    content = content,
                    onContentLayoutChange = calculatedOnContentLayoutChange,
                )
                is TimelineItemLocationContent -> {
                    TimelineItemLocationView(
                        content = content.ensureActiveLiveLocation(),
                        onStopLiveLocationClick = { eventSink(TimelineEvent.StopLiveLocationShare) },
                    )
                }
                is TimelineItemImageContent -> Box {
                    TimelineItemImageView(
                        content = content,
                        hideMediaContent = hideMediaContent,
                        onContentClick = openSharedPost ?: onContentClick,
                        onLongClick = onLongClick,
                        onShowContentClick = onShowContentClick,
                        contentValidationState = contentValidationState,
                    )
                    if (sharedPost?.kind == SharedPost.Kind.Reel || sharedPost?.kind == SharedPost.Kind.Video) SharedPostPlay()
                }
                is TimelineItemStickerContent -> {
                    TimelineItemStickerView(
                        content = content,
                        hideMediaContent = hideMediaContent,
                        onContentClick = onContentClick,
                        onLongClick = onLongClick,
                        onShowClick = onShowContentClick,
                        contentValidationState = contentValidationState,
                    )
                }
                is TimelineItemVideoContent -> {
                    // GIFs and video messages play in the timeline, so they're downloaded as soon as they're shown.
                    val autoplayState = if (content.isGif || content.isRound) {
                        presenterFactories.rememberPresenter<TimelineItemVideoContent, AutoplayVideoState>(content).present()
                    } else {
                        null
                    }
                    val transcriptions = LocalVoiceTranscriptions.current?.collectAsState()
                    val transcription = eventId?.let { transcriptions?.value?.get(it) }
                    if (content.isRound) {
                        AutoTranscribe(eventId, content.mediaSource, content.mimeType, content.filename, content.sharedTranscript)
                    }
                    Column {
                        TimelineItemVideoView(
                            content = content,
                            hideMediaContent = hideMediaContent,
                            onContentClick = onContentClick,
                            onLongClick = onLongClick,
                            onShowContentClick = onShowContentClick,
                            contentValidationState = contentValidationState,
                            autoplayState = autoplayState,
                        )
                        if (transcription != null) {
                            // A video message has no bubble: its text gets one, with room below for the timestamp.
                            VoiceTranscriptionView(
                                transcription = transcription,
                                eventId = eventId,
                                modifier = Modifier
                                    .padding(top = 6.dp, bottom = 28.dp)
                                    .background(ElementTheme.colors.bgSubtleSecondary, RoundedCornerShape(12.dp))
                                    .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                            )
                        }
                    }
                }
                is TimelineItemGalleryContent -> TimelineItemGalleryView(
                    eventId = eventId,
                    content = content,
                    onGalleryItemClick = { index -> onGalleryItemClick(index) },
                    onLongClick = onLongClick,
                )
                is TimelineItemAttachmentsContent -> TimelineItemAttachmentsListView(
                    eventId = eventId,
                    content = content,
                    onGalleryItemClick = { index -> onGalleryItemClick(index) },
                )
                is TimelineItemFileContent -> {
                    TimelineItemFileView(
                        content = content,
                        onContentLayoutChange = calculatedOnContentLayoutChange,
                        contentValidationValue = overallValidationState,
                    )
                }
                is TimelineItemAudioContent -> {
                    TimelineItemAudioView(
                        content = content,
                        onContentLayoutChange = calculatedOnContentLayoutChange,
                        contentValidationValue = overallValidationState,
                    )
                }
                is TimelineItemLegacyCallInviteContent -> TimelineItemLegacyCallInviteView()
                is TimelineItemStateContent -> TimelineItemStateView(
                    content = content,
                )
                is TimelineItemPollContent -> TimelineItemPollView(
                    content = content,
                    eventSink = eventSink,
                )
                is TimelineItemVoiceContent -> {
                    val presenter: Presenter<VoiceMessageState> = presenterFactories.rememberPresenter(content)
                    val transcriptions = LocalVoiceTranscriptions.current?.collectAsState()
                    val transcription = eventId?.let { transcriptions?.value?.get(it) }
                    AutoTranscribe(eventId, content.mediaSource, content.mimeType, content.filename, content.sharedTranscript)
                    Column {
                        TimelineItemVoiceView(
                            state = presenter.present(),
                            content = content,
                            // With a transcription below, the timestamp goes under it rather than next to the waveform.
                            onContentLayoutChange = if (transcription == null) calculatedOnContentLayoutChange else { _ -> },
                            contentValidationValue = overallValidationState,
                        )
                        if (transcription != null) {
                            // Replaces what the waveform reported before the text came. The text can fill its last line,
                            // unless "Edit and send" is below it.
                            val hasText = transcription is Transcription.Done && transcription.text.isNotBlank()
                            LaunchedEffect(hasText) {
                                calculatedOnContentLayoutChange(
                                    if (hasText) ContentAvoidingLayoutData() else ContentAvoidingLayoutData.NotOverlapping
                                )
                            }
                            VoiceTranscriptionView(transcription, eventId)
                        }
                    }
                }
                is TimelineItemRtcNotificationContent -> error("This shouldn't be rendered as the content of a bubble")
            }
        }

        if (showCaption) {
            val padding = if (displayInvalidContent || displayContentNotFound) {
                PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 0.dp)
            } else {
                when (content) {
                    is TimelineItemImageContent,
                    is TimelineItemVideoContent,
                    is TimelineItemGalleryContent,
                    is TimelineItemAttachmentsContent -> PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 0.dp)
                    is TimelineItemTextBasedContent,
                    is TimelineItemAudioContent,
                    is TimelineItemFileContent,
                    is TimelineItemStickerContent,
                    is TimelineItemVoiceContent,
                    is TimelineItemEncryptedContent,
                    is TimelineItemLocationContent,
                    is TimelineItemPollContent,
                    is TimelineItemRtcNotificationContent,
                    is TimelineItemStateContent,
                    TimelineItemLegacyCallInviteContent,
                    TimelineItemRedactedContent,
                    TimelineItemUnknownContent -> PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                }
            }
            if (sharedPost != null && openSharedPost != null) {
                SharedPostInfo(
                    post = sharedPost,
                    onClick = openSharedPost,
                    onContentLayoutChange = onContentLayoutChange,
                    modifier = Modifier.padding(padding),
                )
            } else CaptionView(
                modifier = Modifier.padding(padding),
                caption = caption,
                formattedCaption = content.formattedCaptionOrNull(),
                captionTree = content.captionTreeOrNull(),
                onLinkClick = onLinkClick,
                onLinkLongClick = onLinkLongClick,
                onContentLayoutChange = onContentLayoutChange,
            )
        }
    }
}

@Composable
private fun CaptionView(
    caption: String,
    formattedCaption: CharSequence?,
    captionTree: DocumentNode?,
    onLinkClick: (Link) -> Unit,
    onLinkLongClick: (Link) -> Unit,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit,
    modifier: Modifier = Modifier,
) {
    // When the new timeline event renderer is enabled and the caption has a parsed tree, render it
    // natively with Compose. Otherwise fall back to the legacy rich text editor view below.
    if (LocalTimelineEventRendererConfig.current.isComposeRendererEnabled && captionTree != null) {
        Box(modifier.semantics { contentDescription = caption }) {
            HtmlMessageContent(
                node = captionTree,
                currentUserId = LocalTimelineEventRendererConfig.current.currentUserId,
                onLinkClick = { url, text -> onLinkClick(Link(url = url, text = text)) },
                onLinkLongClick = { url, text -> onLinkLongClick(Link(url = url, text = text)) },
                onContentLayoutChange = { data ->
                    onContentLayoutChange(
                        ContentAvoidingLayoutData(
                            contentWidth = data.contentWidth,
                            contentHeight = data.contentHeight,
                            nonOverlappingContentWidth = data.nonOverlappingContentWidth,
                            nonOverlappingContentHeight = data.nonOverlappingContentHeight,
                        )
                    )
                },
            )
        }
    } else {
        val displayedCaption = if (LocalInspectionMode.current) {
            SpannedString(caption)
        } else {
            formattedCaption ?: SpannedString(caption)
        }
        CompositionLocalProvider(
            LocalContentColor provides ElementTheme.colors.textPrimary,
            LocalTextStyle provides ElementTheme.typography.fontBodyLgRegular
        ) {
            EditorStyledText(
                modifier = modifier,
                text = displayedCaption,
                style = ElementRichTextEditorStyle.textStyle(fontScale = LocalTimelineEventRendererConfig.current.fontScale),
                onLinkClickedListener = onLinkClick,
                onLinkLongClickedListener = onLinkLongClick,
                releaseOnDetach = false,
                onTextLayout = ContentAvoidingLayout.measureLegacyLastTextLine(onContentLayoutChange = onContentLayoutChange),
            )
        }
    }
}

@Composable
private fun ValidateMediaHelper(
    eventId: EventId,
    content: TimelineItemEventContent,
    contentValidationState: ContentValidationState,
    eventSink: (TimelineEvent.TimelineItemEvent) -> Unit,
) {
    val mediaSources = when (content) {
        is TimelineItemImageContent -> listOfNotNull(content.thumbnailSource, content.mediaSource)
        is TimelineItemStickerContent -> listOfNotNull(content.thumbnailSource, content.mediaSource)
        is TimelineItemVideoContent -> listOfNotNull(content.thumbnailSource, content.mediaSource)
        is TimelineItemFileContent -> listOfNotNull(content.thumbnailSource, content.mediaSource)
        is TimelineItemAudioContent -> listOf(content.mediaSource)
        is TimelineItemVoiceContent -> listOf(content.mediaSource)
        is TimelineItemGalleryContent -> content.items.flatMap { listOfNotNull(it.thumbnailSource, it.mediaSource) }
        is TimelineItemAttachmentsContent -> content.attachments.flatMap { listOfNotNull(it.thumbnailSource, it.mediaSource) }
        is TimelineItemTextBasedContent,
        is TimelineItemEncryptedContent,
        is TimelineItemLocationContent,
        is TimelineItemPollContent,
        is TimelineItemRtcNotificationContent,
        is TimelineItemStateContent,
        TimelineItemLegacyCallInviteContent,
        TimelineItemRedactedContent,
        TimelineItemUnknownContent -> return
    }
    val updatedEventSink by rememberUpdatedState(eventSink)
    LaunchedEffect(eventId, mediaSources) {
        updatedEventSink(TimelineEvent.ValidateMedia(eventId, mediaSources, contentValidationState))
    }
}

/** Shows the text of a voice or video message as soon as it's shown: the one it carries or someone made, or a new one. */
@Composable
private fun AutoTranscribe(eventId: EventId?, mediaSource: MediaSource, mimeType: String, filename: String, shared: String?) {
    val transcriber = LocalVoiceTranscriber.current ?: return
    if (eventId == null) return
    LaunchedEffect(eventId) {
        transcriber.autoTranscribe(eventId, mediaSource, mimeType, filename, shared)
    }
}
