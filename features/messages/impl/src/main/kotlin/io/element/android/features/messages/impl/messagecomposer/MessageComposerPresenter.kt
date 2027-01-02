/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.Manifest
import android.annotation.SuppressLint
import android.net.Uri
import android.text.TextUtils
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import im.vector.app.features.analytics.plan.Composer
import im.vector.app.features.analytics.plan.Interaction
import io.element.android.features.contentscanner.api.ContentScannerService
import io.element.android.features.location.api.LocationService
import io.element.android.features.messages.api.timeline.TextPillificator
import io.element.android.features.messages.impl.AnonymousViewing
import io.element.android.features.messages.impl.MessagesNavigator
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.attachments.preview.error.sendAttachmentError
import io.element.android.features.messages.impl.attachments.tray.AttachedMedia
import io.element.android.features.messages.impl.attachments.tray.AttachmentsMessage
import io.element.android.features.messages.impl.attachments.tray.AttachmentsSender
import io.element.android.features.messages.impl.attachments.tray.ComposerAttachments
import io.element.android.features.messages.impl.attachments.tray.ComposerPlace
import io.element.android.features.messages.impl.attachments.tray.isUnverifiedDevice
import io.element.android.features.messages.impl.draft.ComposerDraftService
import io.element.android.features.messages.impl.messagecomposer.suggestions.RoomAliasSuggestionsDataSource
import io.element.android.features.messages.impl.messagecomposer.suggestions.SuggestionsProcessor
import io.element.android.features.messages.impl.roundvideo.RoundVideoProcessor
import io.element.android.features.messages.impl.telemat.TelematChat
import io.element.android.features.messages.impl.timeline.TimelineController
import io.element.android.features.messages.impl.voicemessages.transcription.VoiceTranscriber
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.emoji.api.picker.EmojiPickerPresenter
import io.element.android.libraries.emoji.api.recentemojis.AddRecentEmoji
import io.element.android.libraries.emoji.api.recentemojis.GetRecentEmojis
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.draft.DraftSync
import io.element.android.libraries.matrix.api.permalink.MentionLinkBuilder
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.IntentionalMention
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.api.room.getBestName
import io.element.android.libraries.matrix.api.room.getDirectRoomMember
import io.element.android.libraries.matrix.api.room.powerlevels.use
import io.element.android.libraries.matrix.api.scheduled.ScheduledRelation
import io.element.android.libraries.matrix.api.timeline.TimelineException
import io.element.android.libraries.matrix.api.timeline.item.event.mediaSources
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import io.element.android.libraries.matrix.ui.media.contentvalidation.EventContentValidationCache
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.matrix.ui.messages.reply.content
import io.element.android.libraries.matrix.ui.messages.reply.eventId
import io.element.android.libraries.matrix.ui.messages.reply.map
import io.element.android.libraries.matrix.ui.scheduled.rememberScheduledMessages
import io.element.android.libraries.mediapickers.api.PickerProvider
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.api.MediaSenderFactory
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMediaFactory
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.push.api.notifications.conversations.NotificationConversationService
import io.element.android.libraries.slashcommands.api.SlashCommand
import io.element.android.libraries.slashcommands.api.SlashCommandService
import io.element.android.libraries.slashcommands.api.message
import io.element.android.libraries.textcomposer.mentions.MentionSpanProvider
import io.element.android.libraries.textcomposer.mentions.ResolvedSuggestion
import io.element.android.libraries.textcomposer.model.MarkdownTextEditorState
import io.element.android.libraries.textcomposer.model.Message
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.Suggestion
import io.element.android.libraries.textcomposer.model.SuggestionType
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.libraries.textcomposer.model.VideoNoteEvent
import io.element.android.libraries.textcomposer.model.rememberMarkdownTextEditorState
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.services.analytics.api.AnalyticsService
import io.element.android.services.analyticsproviders.api.trackers.captureInteraction
import io.element.android.wysiwyg.compose.RichTextEditorState
import io.element.android.wysiwyg.display.TextDisplay
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import io.element.android.libraries.core.mimetype.MimeTypes.Any as AnyMimeTypes

// How long the circle saying a video message is being sent stays once it's queued: until its echo is in the timeline.
private val VIDEO_MESSAGE_ECHO_DELAY = 500.milliseconds

@Suppress("LargeClass")
@AssistedInject
class MessageComposerPresenter(
    @Assisted private val navigator: MessagesNavigator,
    @Assisted private val timelineController: TimelineController,
    @Assisted private val threadRoot: ThreadId?,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val room: JoinedRoom,
    private val mediaPickerProvider: PickerProvider,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val localMediaFactory: LocalMediaFactory,
    mediaSenderFactory: MediaSenderFactory,
    private val roundVideoProcessor: RoundVideoProcessor,
    private val outgoingFiles: OutgoingFiles,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val analyticsService: AnalyticsService,
    private val locationService: LocationService,
    private val messageComposerContext: DefaultMessageComposerContext,
    private val richTextEditorStateFactory: RichTextEditorStateFactory,
    private val roomAliasSuggestionsDataSource: RoomAliasSuggestionsDataSource,
    private val permalinkParser: PermalinkParser,
    private val mentionLinkBuilder: MentionLinkBuilder,
    permissionsPresenterFactory: PermissionsPresenter.Factory,
    private val draftService: ComposerDraftService,
    private val mentionSpanProvider: MentionSpanProvider,
    private val pillificationHelper: TextPillificator,
    private val suggestionsProcessor: SuggestionsProcessor,
    private val mediaOptimizationConfigProvider: MediaOptimizationConfigProvider,
    private val notificationConversationService: NotificationConversationService,
    private val slashCommandService: SlashCommandService,
    private val contentScannerService: ContentScannerService,
    private val contentValidationCache: EventContentValidationCache,
    private val dispatchers: CoroutineDispatchers,
    emojiPickerPresenterFactory: EmojiPickerPresenter.Factory,
    getRecentEmojis: GetRecentEmojis,
    private val addRecentEmoji: AddRecentEmoji,
    private val matrixClient: MatrixClient,
    private val anonymousViewing: AnonymousViewing,
    private val draftSync: DraftSync,
    private val voiceTranscriber: VoiceTranscriber,
    private val telematChat: TelematChat,
    private val composerAttachments: ComposerAttachments,
    private val attachmentsSender: AttachmentsSender,
) : Presenter<MessageComposerState> {
    @AssistedFactory
    interface Factory {
        fun create(
            timelineController: TimelineController,
            navigator: MessagesNavigator,
            threadRoot: ThreadId?,
        ): MessageComposerPresenter
    }

    private val isInThread = threadRoot != null
    private val place = ComposerPlace(room.roomId, threadRoot)
    private val mediaSender = mediaSenderFactory.create(timelineMode = timelineController.mainTimelineMode())

    private val cameraPermissionPresenter = permissionsPresenterFactory.create(Manifest.permission.CAMERA)
    private val emojiPickerPresenter = emojiPickerPresenterFactory.create(getRecentEmojis)
    private var pendingEvent: MessageComposerEvent? = null
    private val suggestionSearchTrigger = MutableStateFlow<Suggestion?>(null)

    // Used to disable some UI related elements in tests
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var isTesting: Boolean = false

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var showTextFormatting: Boolean by mutableStateOf(false)

    @SuppressLint("UnsafeOptInUsageError")
    @Composable
    override fun present(): MessageComposerState {
        val localCoroutineScope = rememberCoroutineScope()

        val roomInfo by room.roomInfoFlow.collectAsState()

        val richTextEditorState = richTextEditorStateFactory.remember()
        if (isTesting) {
            richTextEditorState.isReadyToProcessActions = true
        }
        val markdownTextEditorState = rememberMarkdownTextEditorState(initialText = null, initialFocus = false)

        // Telemat: the draft kept the same on the user's other devices, the web's tabs included.
        LaunchedEffect(Unit) {
            if (threadRoot != null) return@LaunchedEffect
            launch {
                snapshotFlow { markdownTextEditorState.text.toString() }
                    .drop(1)
                    .collect {
                        if (messageComposerContext.composerMode.isEditing) return@collect
                        val text = currentComposerMessage(markdownTextEditorState, richTextEditorState, withMentions = false).markdown
                        draftSync.publish(room.roomId, text)
                    }
            }
            draftSync.remoteDrafts(room.roomId).collect { remote ->
                // Only over what came from there before, or nothing: not over what's being typed here.
                val current = currentComposerMessage(markdownTextEditorState, richTextEditorState, withMentions = false).markdown
                if (!messageComposerContext.composerMode.isEditing && (current.isBlank() || current == remote.previousText)) {
                    setText(remote.text, markdownTextEditorState, richTextEditorState)
                }
            }
        }

        val scheduledMessagesService = matrixClient.scheduledMessagesService
        val allScheduledMessages = rememberScheduledMessages(scheduledMessagesService)
        val scheduledMessages = remember(allScheduledMessages) {
            allScheduledMessages.filter { it.roomId == room.roomId }.toImmutableList()
        }

        val cameraPermissionState = cameraPermissionPresenter.present()

        val canShareLocation by remember { locationService.isServiceAvailable() }.collectAsState()

        val tray by remember { composerAttachments.tray(place) }.collectAsState(composerAttachments.current(place))

        val galleryPicker = mediaPickerProvider.registerGalleryMultiPicker { uris ->
            localCoroutineScope.attach(uris)
        }
        val filesPicker = mediaPickerProvider.registerFileMultiPicker(AnyMimeTypes) { uris ->
            localCoroutineScope.attach(uris, sendAsFile = true)
        }
        val cameraPhotoPicker = mediaPickerProvider.registerCameraPhotoPicker { uri ->
            localCoroutineScope.attachCopy(uri, MimeTypes.Jpeg)
        }
        val cameraVideoPicker = mediaPickerProvider.registerCameraVideoPicker { uri ->
            localCoroutineScope.attachCopy(uri, MimeTypes.Mp4)
        }
        val isFullScreen = rememberSaveable {
            mutableStateOf(false)
        }
        var showAttachmentSourcePicker: Boolean by remember { mutableStateOf(false) }
        var showVideoMessageRecorder: Boolean by remember { mutableStateOf(false) }
        var videoNoteHold: VideoNoteHold? by remember { mutableStateOf(null) }
        var videoNoteDragX by remember { mutableFloatStateOf(0f) }
        var videoNoteDragY by remember { mutableFloatStateOf(0f) }
        var isVoiceHold by remember { mutableStateOf(false) }
        val sendingVideoMessages = remember { mutableStateListOf<SendingVideoMessage>() }
        var showEmojiPicker: Boolean by remember { mutableStateOf(false) }
        // The picker presenter is composed only while the picker is visible, so recent emojis reload each time it opens.
        val emojiPickerState = if (showEmojiPicker) {
            val pickerState = emojiPickerPresenter.present()
            if (pickerState.isReady) ComposerEmojiPickerState.Shown(pickerState) else ComposerEmojiPickerState.Loading
        } else {
            ComposerEmojiPickerState.Hidden
        }

        val sendTypingNotifications by remember {
            sessionPreferencesStore.isSendTypingNotificationsEnabled()
        }.collectAsState(initial = true)

        LaunchedEffect(cameraPermissionState.permissionGranted) {
            if (cameraPermissionState.permissionGranted) {
                // pendingEvent can only be one of the camera events, no need to list all the other MessageComposerEvents
                @Suppress("ElseCaseInsteadOfExhaustiveWhen")
                when (pendingEvent) {
                    is MessageComposerEvent.PickAttachmentSource.PhotoFromCamera -> cameraPhotoPicker.launch()
                    is MessageComposerEvent.PickAttachmentSource.VideoFromCamera -> cameraVideoPicker.launch()
                    else -> Unit
                }
                pendingEvent = null
            }
        }

        val suggestions = remember { mutableStateListOf<ResolvedSuggestion>() }
        ResolveSuggestionsEffect(suggestions)

        DisposableEffect(Unit) {
            // Declare that the user is not typing anymore when the composer is disposed
            onDispose {
                sessionCoroutineScope.launch {
                    if (sendTypingNotifications && !anonymousViewing.isActive.value) {
                        room.typingNotice(false)
                    }
                }
            }
        }

        val textEditorState by rememberUpdatedState(
            if (showTextFormatting) {
                TextEditorState.Rich(richTextEditorState, roomInfo.isEncrypted == true)
            } else {
                TextEditorState.Markdown(markdownTextEditorState, roomInfo.isEncrypted == true)
            }
        )

        val slashCommandAction = remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.Uninitialized) }

        LaunchedEffect(Unit) {
            val draft = draftService.loadDraft(
                roomId = room.roomId,
                threadRoot = threadRoot,
                isVolatile = false
            )
            if (draft != null) {
                applyDraft(draft, markdownTextEditorState, richTextEditorState)
            }
            // The text of files that couldn't be sent, or were stopped.
            composerAttachments.tray(place).filter { it.returnedTexts.isNotEmpty() }.collect {
                snapshotFlow { messageComposerContext.composerMode.isEditing }.first { isEditing -> !isEditing }
                composerAttachments.takeReturnedTexts(place).asReversed().forEach { putBack(it, markdownTextEditorState, richTextEditorState) }
            }
        }

        fun handleEvent(event: MessageComposerEvent) {
            when (event) {
                MessageComposerEvent.ToggleFullScreenState -> isFullScreen.value = !isFullScreen.value
                MessageComposerEvent.CloseSpecialMode -> {
                    if (messageComposerContext.composerMode.isEditing) {
                        localCoroutineScope.launch {
                            resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = true)
                        }
                    } else {
                        messageComposerContext.composerMode = MessageComposerMode.Normal
                    }
                }
                is MessageComposerEvent.ScheduleMessage -> {
                    sessionCoroutineScope.scheduleMessage(event.sendAtMillis, markdownTextEditorState, richTextEditorState)
                }
                is MessageComposerEvent.CancelScheduledMessage -> sessionCoroutineScope.launch {
                    scheduledMessagesService.cancel(event.delayId).onFailure {
                        Timber.e(it, "Failed to cancel a scheduled message")
                        snackbarDispatcher.post(SnackbarMessage(messageResId = 0, text = "Couldn't delete the scheduled message"))
                    }
                }
                is MessageComposerEvent.EditScheduledMessage -> sessionCoroutineScope.launch {
                    scheduledMessagesService.replace(event.delayId, event.body, event.sendAtMillis)
                        .onFailure {
                            Timber.e(it, "Failed to change a scheduled message")
                            snackbarDispatcher.post(SnackbarMessage(messageResId = 0, text = "Couldn't change the scheduled message"))
                        }
                }
                is MessageComposerEvent.SendScheduledMessageNow -> sessionCoroutineScope.launch {
                    scheduledMessagesService.sendNow(event.delayId).onFailure {
                        Timber.e(it, "Failed to send a scheduled message")
                        snackbarDispatcher.post(SnackbarMessage(messageResId = 0, text = "Couldn't send the scheduled message"))
                    }
                }
                is MessageComposerEvent.SendMessage -> {
                    sessionCoroutineScope.sendMessage(
                        markdownTextEditorState = markdownTextEditorState,
                        richTextEditorState = richTextEditorState,
                        slashCommandAction = slashCommandAction,
                    )
                }
                is MessageComposerEvent.SendUri -> {
                    // The keyboard may delete it as soon as it's handed over.
                    sessionCoroutineScope.attachCopy(event.uri)
                }
                is MessageComposerEvent.OpenAttachment -> navigator.navigateToAttachedMedia(event.id)
                is MessageComposerEvent.RemoveAttachment -> composerAttachments.remove(place, event.id)
                MessageComposerEvent.RemoveAllAttachments -> composerAttachments.removeAll(place)
                MessageComposerEvent.CancelSendingAttachments -> attachmentsSender.cancel(place)
                is MessageComposerEvent.SetMode -> {
                    localCoroutineScope.setMode(event.composerMode, markdownTextEditorState, richTextEditorState)
                }
                MessageComposerEvent.AddAttachment -> localCoroutineScope.launch {
                    showAttachmentSourcePicker = true
                }
                MessageComposerEvent.DismissAttachmentMenu -> showAttachmentSourcePicker = false
                MessageComposerEvent.OpenEmojiPicker -> showEmojiPicker = true
                MessageComposerEvent.DismissEmojiPicker -> showEmojiPicker = false
                MessageComposerEvent.DeleteBackward -> markdownTextEditorState.deleteBackward()
                is MessageComposerEvent.InsertText -> {
                    if (showTextFormatting) {
                        localCoroutineScope.launch {
                            richTextEditorState.setHtml(
                                listOf(richTextEditorState.messageHtml, TextUtils.htmlEncode(event.text)).filter { it.isNotEmpty() }.joinToString(" ")
                            )
                            richTextEditorState.requestFocus()
                        }
                    } else {
                        markdownTextEditorState.insertTextApart(event.text)
                        markdownTextEditorState.requestFocusAction()
                    }
                }
                is MessageComposerEvent.InsertEmoji -> {
                    markdownTextEditorState.insertText(event.emoji)
                    sessionCoroutineScope.launch(dispatchers.io) {
                        addRecentEmoji(event.emoji).onFailure { Timber.e(it, "Failed to save recent emoji") }
                    }
                }
                is MessageComposerEvent.PickAttachmentSource.Media -> {
                    showAttachmentSourcePicker = false
                    localCoroutineScope.attach(event.uris)
                }
                MessageComposerEvent.PickAttachmentSource.FromGallery -> localCoroutineScope.launch {
                    showAttachmentSourcePicker = false
                    galleryPicker.launch()
                }
                MessageComposerEvent.PickAttachmentSource.FromFiles -> localCoroutineScope.launch {
                    showAttachmentSourcePicker = false
                    filesPicker.launch()
                }
                MessageComposerEvent.PickAttachmentSource.PhotoFromCamera -> localCoroutineScope.launch {
                    showAttachmentSourcePicker = false
                    if (cameraPermissionState.permissionGranted) {
                        cameraPhotoPicker.launch()
                    } else {
                        pendingEvent = event
                        cameraPermissionState.eventSink(PermissionsEvent.RequestPermissions)
                    }
                }
                MessageComposerEvent.PickAttachmentSource.VideoFromCamera -> localCoroutineScope.launch {
                    showAttachmentSourcePicker = false
                    if (cameraPermissionState.permissionGranted) {
                        cameraVideoPicker.launch()
                    } else {
                        pendingEvent = event
                        cameraPermissionState.eventSink(PermissionsEvent.RequestPermissions)
                    }
                }
                MessageComposerEvent.PickAttachmentSource.Location -> {
                    showAttachmentSourcePicker = false
                    // Navigation to the location picker screen is done at the view layer
                }
                MessageComposerEvent.PickAttachmentSource.Poll -> {
                    showAttachmentSourcePicker = false
                    // Navigation to the create poll screen is done at the view layer
                }
                MessageComposerEvent.PickAttachmentSource.VideoMessage -> {
                    showAttachmentSourcePicker = false
                    showVideoMessageRecorder = true
                }
                MessageComposerEvent.DismissVideoMessageRecorder -> {
                    showVideoMessageRecorder = false
                    videoNoteHold = null
                }
                is MessageComposerEvent.VideoNote -> when (val videoNoteEvent = event.event) {
                    VideoNoteEvent.Start -> {
                        videoNoteHold = VideoNoteHold.Holding
                        videoNoteDragX = 0f
                        videoNoteDragY = 0f
                        showVideoMessageRecorder = true
                    }
                    is VideoNoteEvent.Drag -> {
                        videoNoteDragX = videoNoteEvent.x
                        videoNoteDragY = videoNoteEvent.y
                    }
                    is VideoNoteEvent.VoiceHold -> {
                        isVoiceHold = videoNoteEvent.isHolding
                        videoNoteDragX = 0f
                        videoNoteDragY = 0f
                    }
                    VideoNoteEvent.Lock -> if (showVideoMessageRecorder) {
                        videoNoteHold = VideoNoteHold.Locked
                        videoNoteDragX = 0f
                        videoNoteDragY = 0f
                    }
                    is VideoNoteEvent.Stop -> if (showVideoMessageRecorder) {
                        videoNoteHold = if (videoNoteEvent.cancel) VideoNoteHold.ReleasedToCancel else VideoNoteHold.ReleasedToSend
                    }
                }
                is MessageComposerEvent.SendVideoMessage -> {
                    showVideoMessageRecorder = false
                    videoNoteHold = null
                    val inReplyToEventId = (messageComposerContext.composerMode as? MessageComposerMode.Reply)?.eventId
                    localCoroutineScope.launch { sendVideoMessage(event.file, inReplyToEventId, sendingVideoMessages) }
                }
                is MessageComposerEvent.ToggleTextFormatting -> {
                    showAttachmentSourcePicker = false
                    // The emoji picker is available only alongside the markdown editor.
                    showEmojiPicker = false
                    localCoroutineScope.toggleTextFormatting(event.enabled, markdownTextEditorState, richTextEditorState)
                }
                is MessageComposerEvent.Error -> {
                    analyticsService.trackError(event.error)
                }
                is MessageComposerEvent.TypingNotice -> {
                    if (sendTypingNotifications && !anonymousViewing.isActive.value) {
                        localCoroutineScope.launch {
                            room.typingNotice(event.isTyping)
                        }
                    }
                }
                is MessageComposerEvent.SuggestionReceived -> {
                    suggestionSearchTrigger.value = event.suggestion
                }
                is MessageComposerEvent.InsertSuggestion -> {
                    localCoroutineScope.launch {
                        if (showTextFormatting) {
                            when (val suggestion = event.resolvedSuggestion) {
                                is ResolvedSuggestion.AtRoom -> {
                                    richTextEditorState.insertAtRoomMentionAtSuggestion()
                                }
                                is ResolvedSuggestion.Member -> {
                                    val text = suggestion.roomMember.getBestName()
                                    val link = mentionLinkBuilder.forUser(suggestion.roomMember.userId).getOrNull() ?: return@launch
                                    richTextEditorState.insertMentionAtSuggestion(text = text, link = link)
                                }
                                is ResolvedSuggestion.Alias -> {
                                    val text = suggestion.roomAlias.value
                                    val link = mentionLinkBuilder.forRoomAlias(suggestion.roomAlias).getOrNull() ?: return@launch
                                    richTextEditorState.insertMentionAtSuggestion(text = text, link = link)
                                }
                                is ResolvedSuggestion.Command -> {
                                    richTextEditorState.replaceSuggestion(suggestion.command.command)
                                }
                                is ResolvedSuggestion.QuickReply -> richTextEditorState.replaceSuggestion(suggestion.text)
                            }
                        } else if (markdownTextEditorState.currentSuggestion != null) {
                            markdownTextEditorState.insertSuggestion(
                                resolvedSuggestion = event.resolvedSuggestion,
                                mentionSpanProvider = mentionSpanProvider,
                            )
                            suggestionSearchTrigger.value = null
                        }
                    }
                }
                MessageComposerEvent.SaveDraft -> {
                    val draft = createDraftFromState(markdownTextEditorState, richTextEditorState)
                    sessionCoroutineScope.updateDraft(draft, isVolatile = false)
                    if (threadRoot == null) {
                        draftSync.settle(room.roomId, draft?.takeIf { it.draftType !is ComposerDraftType.Edit }?.plainText.orEmpty())
                    }
                }
                MessageComposerEvent.ClearSlashError -> {
                    slashCommandAction.value = AsyncAction.Uninitialized
                }
            }
        }

        val resolveMentionDisplay = remember {
            { text: String, url: String ->
                val mentionSpan = mentionSpanProvider.getMentionSpanFor(text, url)
                if (mentionSpan != null) {
                    TextDisplay.Custom(mentionSpan)
                } else {
                    TextDisplay.Plain
                }
            }
        }

        val resolveAtRoomMentionDisplay = remember {
            {
                val mentionSpan = mentionSpanProvider.createEveryoneMentionSpan()
                TextDisplay.Custom(mentionSpan)
            }
        }

        return MessageComposerState(
            textEditorState = textEditorState,
            isFullScreen = isFullScreen.value,
            mode = messageComposerContext.composerMode,
            isInThreadTimeline = isInThread,
            showAttachmentSourcePicker = showAttachmentSourcePicker,
            showVideoMessageRecorder = showVideoMessageRecorder,
            videoNoteHold = videoNoteHold,
            videoNoteDragX = videoNoteDragX,
            videoNoteDragY = videoNoteDragY,
            isVoiceHold = isVoiceHold,
            emojiPickerState = emojiPickerState,
            showTextFormatting = showTextFormatting,
            canShareLocation = canShareLocation,
            suggestions = suggestions.toImmutableList(),
            resolveMentionDisplay = resolveMentionDisplay,
            resolveAtRoomMentionDisplay = resolveAtRoomMentionDisplay,
            slashCommandAction = slashCommandAction.value,
            scheduledMessages = scheduledMessages,
            sendingVideoMessages = sendingVideoMessages.toImmutableList(),
            attachments = tray.items.toImmutableList(),
            preparingAttachments = tray.preparing.toImmutableList(),
            eventSink = ::handleEvent,
        )
    }

    @OptIn(FlowPreview::class)
    @Composable
    private fun ResolveSuggestionsEffect(
        suggestions: SnapshotStateList<ResolvedSuggestion>,
    ) {
        LaunchedEffect(Unit) {
            val currentUserId = room.sessionId

            suspend fun canSendRoomMention(): Boolean {
                val userCanSendAtRoom = room.roomPermissions().use(false) { perms ->
                    perms.canOwnUserTriggerRoomNotification()
                }
                return !room.isDm() && userCanSendAtRoom
            }

            // This will trigger a search immediately when `@` is typed
            val mentionStartTrigger = suggestionSearchTrigger.filter { it?.text.isNullOrEmpty() }
            // This will start a search when the user changes the text after the `@` with a debounce to prevent too much wasted work
            val mentionCompletionTrigger = suggestionSearchTrigger.debounce(0.3.seconds).filter { !it?.text.isNullOrEmpty() }

            val mentionTriggerFlow = merge(mentionStartTrigger, mentionCompletionTrigger)

            // Refresh the room members, which are only loaded on demand, when a mention starts
            launch {
                suggestionSearchTrigger
                    .distinctUntilChangedBy { it?.type }
                    .filter { it?.type == SuggestionType.Mention }
                    .collect { room.updateMembers() }
            }

            val roomAliasSuggestionsFlow = roomAliasSuggestionsDataSource
                .getAllRoomAliasSuggestions()
                .stateIn(this, SharingStarted.Lazily, emptyList())

            combine(mentionTriggerFlow, room.membersStateFlow, roomAliasSuggestionsFlow) { suggestion, roomMembersState, roomAliasSuggestions ->
                val result = suggestionsProcessor.process(
                    suggestion = suggestion,
                    roomMembersState = roomMembersState,
                    roomAliasSuggestions = roomAliasSuggestions,
                    currentUserId = currentUserId,
                    canSendRoomMention = ::canSendRoomMention,
                    isInThread = isInThread,
                )
                suggestions.clear()
                if (suggestion?.type == SuggestionType.Command && suggestion.start == 0) {
                    suggestions.addAll(telematChat.quickReplies.matching(suggestion.text).map(ResolvedSuggestion::QuickReply))
                }
                suggestions.addAll(result)
            }
                .collect()
        }
    }

    /** Scheduled messages are texts and files, which may be a reply or in a thread: a slash command is sent as its text. */
    private fun CoroutineScope.scheduleMessage(
        sendAtMillis: Long,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
    ) = launch {
        val message = currentComposerMessage(markdownTextEditorState, richTextEditorState, withMentions = false).telematFormatted()
        val mode = messageComposerContext.composerMode
        val attached = if (mode.isEditing) emptyList() else composerAttachments.take(place)
        if (attached.isNotEmpty()) {
            val scheduled = createDraftFromState(markdownTextEditorState, richTextEditorState)
            resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = false)
            sendAttachments(attached, message, mode, scheduled, sendAtMillis)
            return@launch
        }
        if (message.markdown.isBlank()) return@launch
        val replyTo = (mode as? MessageComposerMode.Reply)?.replyToDetails
        val relation = ScheduledRelation(threadRoot, replyTo?.eventId(), replyTo?.senderId())
        matrixClient.scheduledMessagesService.schedule(room.roomId, message.markdown, message.html, sendAtMillis, relation)
            .onSuccess {
                resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = false)
            }
            .onFailure { cause ->
                Timber.e(cause, "Failed to schedule a message")
                snackbarDispatcher.post(SnackbarMessage(if (cause.isUnverifiedDevice()) R.string.screen_room_schedule_unverified_device else CommonStrings.error_unknown))
            }
    }

    private fun CoroutineScope.sendMessage(
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
        slashCommandAction: MutableState<AsyncAction<Unit>>,
    ) = launch {
        val message = currentComposerMessage(markdownTextEditorState, richTextEditorState, withMentions = true).telematFormatted()
        val capturedMode = messageComposerContext.composerMode

        val slashCommand = if (capturedMode is MessageComposerMode.Normal) {
            slashCommandService.parse(
                textMessage = message.markdown,
                formattedMessage = message.html,
                isInThreadTimeline = isInThread,
            )
        } else {
            SlashCommand.NotACommand
        }

        when (slashCommand) {
            is SlashCommand.NotACommand -> Unit
            is SlashCommand.Error -> {
                slashCommandAction.value = AsyncAction.Failure(Exception(slashCommand.message()))
                return@launch
            }
            is SlashCommand.SlashCommandNavigation -> {
                when (slashCommand) {
                    is SlashCommand.ShowUser -> {
                        navigator.navigateToMember(slashCommand.userId)
                    }
                    SlashCommand.DevTools -> {
                        navigator.navigateToDeveloperSettings()
                    }
                }
                resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = capturedMode is MessageComposerMode.Edit)
                return@launch
            }
            is SlashCommand.SlashCommandSendMessage -> {
                timelineController.invokeOnCurrentTimeline {
                    slashCommandService.proceedSendMessage(slashCommand, this)
                        .onFailure { cause ->
                            Timber.e(cause, "Failed to proceed with admin slash command")
                            slashCommandAction.value = AsyncAction.Failure(cause)
                        }
                        .onSuccess {
                            // Reset composer
                            resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = capturedMode is MessageComposerMode.Edit)
                        }
                }
                return@launch
            }
            is SlashCommand.SlashCommandAdmin -> {
                slashCommandAction.value = AsyncAction.Loading
                slashCommandService.proceedAdmin(slashCommand)
                    .onFailure { cause ->
                        Timber.e(cause, "Failed to proceed with admin slash command")
                        slashCommandAction.value = AsyncAction.Failure(cause)
                    }
                    .onSuccess {
                        // Reset composer
                        resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = capturedMode is MessageComposerMode.Edit)
                        slashCommandAction.value = AsyncAction.Uninitialized
                    }
                return@launch
            }
        }

        val attached = if (capturedMode.isEditing) emptyList() else composerAttachments.take(place)
        // Send was tapped twice.
        if (attached.isEmpty() && message.markdown.isBlank() && !capturedMode.isEditing) return@launch
        val sent = createDraftFromState(markdownTextEditorState, richTextEditorState)
        // Reset composer right away
        resetComposer(markdownTextEditorState, richTextEditorState, fromEdit = capturedMode is MessageComposerMode.Edit)
        if (attached.isNotEmpty()) {
            sendAttachments(attached, message, capturedMode, sent)
        } else when (capturedMode) {
            is MessageComposerMode.Attachment,
            is MessageComposerMode.Normal -> timelineController.invokeOnCurrentTimeline {
                telematChat.undoSend.send(timeline = this, putBack = { putBack(sent, markdownTextEditorState, richTextEditorState) }) {
                    sendMessage(
                        body = message.markdown,
                        htmlBody = message.html,
                        intentionalMentions = message.intentionalMentions
                    )
                }
            }
            is MessageComposerMode.Edit -> {
                timelineController.invokeOnCurrentTimeline {
                    // First try to edit the message in the current timeline
                    editMessage(capturedMode.eventOrTransactionId, message.markdown, message.html, message.intentionalMentions)
                        .onFailure { cause ->
                            val eventId = capturedMode.eventOrTransactionId.eventId
                            if (cause is TimelineException.EventNotFound && eventId != null) {
                                // if the event is not found in the timeline, try to edit the message directly
                                room.editMessage(eventId, message.markdown, message.html, message.intentionalMentions)
                            }
                        }
                }
            }
            is MessageComposerMode.EditCaption -> {
                timelineController.invokeOnCurrentTimeline {
                    editCaption(
                        capturedMode.eventOrTransactionId,
                        caption = message.markdown,
                        formattedCaption = message.html
                    )
                }
            }
            is MessageComposerMode.Reply -> {
                timelineController.invokeOnCurrentTimeline {
                    telematChat.undoSend.send(
                        timeline = this,
                        putBack = { putBack(sent, markdownTextEditorState, richTextEditorState) },
                        onSent = { telematChat.reminders.onReply(capturedMode.eventId) },
                    ) {
                        replyMessage(
                            body = message.markdown,
                            htmlBody = message.html,
                            intentionalMentions = message.intentionalMentions,
                            repliedToEventId = capturedMode.eventId,
                        )
                    }
                }
            }
        }

        val roomInfo = room.info()
        val roomMembers = room.membersStateFlow.value

        notificationConversationService.onSendMessage(
            sessionId = room.sessionId,
            roomId = roomInfo.id,
            roomName = roomInfo.name,
            roomIsDirect = roomInfo.isDm,
            roomAvatarUrl = roomInfo.avatarUrl ?: roomMembers.getDirectRoomMember(roomInfo = roomInfo, sessionId = room.sessionId)?.avatarUrl,
        )

        analyticsService.capture(
            Composer(
                inThread = capturedMode.inThread,
                isEditing = capturedMode.isEditing,
                isReply = capturedMode.isReply,
                // Set proper type when we'll be sending other types of messages.
                messageType = Composer.MessageType.Text,
            )
        )
    }

    private fun sendAttachments(
        items: List<AttachedMedia>,
        message: Message,
        mode: MessageComposerMode,
        sent: ComposerDraft?,
        sendAtMillis: Long? = null,
    ) {
        val inReplyToEventId = (mode as? MessageComposerMode.Reply)?.eventId
        val hasText = message.markdown.isNotBlank()
        attachmentsSender.send(
            message = AttachmentsMessage(
                place = place,
                items = items,
                caption = message.markdown.takeIf { hasText },
                formattedCaption = message.html.takeIf { hasText },
                inReplyToEventId = inReplyToEventId,
                // Without a text there's no draft, but there's a reply to put back.
                draft = sent ?: inReplyToEventId?.let { ComposerDraft(plainText = "", htmlText = null, draftType = ComposerDraftType.Reply(it)) },
                inReplyToSender = (mode as? MessageComposerMode.Reply)?.replyToDetails?.senderId(),
                sendAtMillis = sendAtMillis,
            ),
            room = room,
            mediaSender = mediaSender,
            // A message that can still be taken back was written before.
            beforeSending = { telematChat.undoSend.releaseNow() },
            onSent = { if (sendAtMillis == null) inReplyToEventId?.let(telematChat.reminders::onReply) },
        )
    }

    // Creating the LocalMedia queries the ContentResolver and can decode the media, so do it off the main thread
    private suspend fun createLocalMedia(
        uri: Uri,
        mimeType: String?,
    ) = withContext(dispatchers.io) {
        localMediaFactory.createFromUri(
            uri = uri,
            mimeType = mimeType,
            name = null,
            formattedFileSize = null,
        )
    }

    /** Puts what was picked in the message box, to be sent with the text. */
    private fun CoroutineScope.attach(
        uris: List<Uri>,
        sendAsFile: Boolean = false,
    ) = launch {
        val items = uris.map { uri -> AttachedMedia(Attachment.Media(createLocalMedia(uri, mimeType = null), sendAsFile = sendAsFile)) }
        composerAttachments.add(place, items)
    }

    /** Like [attach], for what won't stay at [uri]: the camera saves the next photo there too. */
    private fun CoroutineScope.attachCopy(
        uri: Uri?,
        mimeType: String? = null,
    ) = launch {
        uri ?: return@launch
        composerAttachments.add(place, listOf(composerAttachments.copyOf(createLocalMedia(uri, mimeType))))
    }

    /** Sends a recorded video message as a circle (MSC4546), which the Telegram bridge turns into a Telegram video message. */
    private suspend fun sendVideoMessage(
        file: File,
        inReplyToEventId: EventId?,
        sending: SnapshotStateList<SendingVideoMessage>,
    ) = coroutineScope {
        // Cropping and preparing it takes a few seconds: a circle says it's on its way, so it doesn't look deleted.
        val placeholder = SendingVideoMessage(id = System.nanoTime())
        sending.add(placeholder)
        launch {
            val frame = roundVideoProcessor.firstFrame(file) ?: return@launch
            val index = sending.indexOfFirst { it.id == placeholder.id }
            if (index >= 0) sending[index] = placeholder.copy(frame = frame)
        }
        try {
            prepareAndSendVideoMessage(file, inReplyToEventId) {
                // Its own echo shows in the timeline as soon as it's queued.
                launch {
                    delay(VIDEO_MESSAGE_ECHO_DELAY)
                    sending.removeAll { it.id == placeholder.id }
                }
            }
        } finally {
            sending.removeAll { it.id == placeholder.id }
        }
    }

    private suspend fun prepareAndSendVideoMessage(
        file: File,
        inReplyToEventId: EventId?,
        directory: TempDirectory = outgoingFiles.newDirectory(),
        onQueued: () -> Unit,
    ) = runCatchingExceptions {
        val square = roundVideoProcessor.cropToSquare(file)
        file.delete()
        // Cropping already encoded it small: transcoding it again would only delay sending.
        val uploadInfo = mediaSender.preProcessMedia(
            uri = Uri.fromFile(square),
            mimeType = MimeTypes.Mp4,
            into = directory,
            mediaOptimizationConfig = mediaOptimizationConfigProvider.get().copy(isVideoAlreadyCompressed = true),
        ).getOrThrow()
        val circle = (uploadInfo as? MediaUploadInfo.Video)?.let { it.copy(videoInfo = it.videoInfo.copy(circle = true)) } ?: uploadInfo
        // Its text is made from a copy, as the video may be gone once sent ("Send voice messages with text").
        val copy = if (voiceTranscriber.sendsTextAfterMessages()) {
            runCatching { File(square.parentFile, "transcript-${square.name}").also { square.copyTo(it, overwrite = true) } }.getOrNull()
        } else {
            null
        }
        onQueued()
        mediaSender.sendPreProcessedMedia(circle, caption = null, formattedCaption = null, inReplyToEventId = inReplyToEventId)
            .onFailure { copy?.delete() }
            .getOrThrow()
        if (copy != null) sessionCoroutineScope.launch { voiceTranscriber.offerToSendText(copy, MimeTypes.Mp4, threadRoot) }
    }
        .also { directory.delete() }
        .onFailure { cause ->
            Timber.e(cause, "Failed to send video message")
            if (cause is CancellationException) throw cause
            snackbarDispatcher.post(SnackbarMessage(sendAttachmentError(cause)))
        }

    private fun CoroutineScope.updateDraft(
        draft: ComposerDraft?,
        isVolatile: Boolean,
    ) = launch {
        draftService.updateDraft(
            roomId = room.roomId,
            draft = draft,
            isVolatile = isVolatile,
            threadRoot = threadRoot,
        )
    }

    /** Puts a message that was taken back in the message box, before what was written since. */
    private suspend fun putBack(
        sent: ComposerDraft?,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
    ) = withContext(dispatchers.main) {
        sent ?: return@withContext
        val since = createDraftFromState(markdownTextEditorState, richTextEditorState)?.takeIf { it.draftType !is ComposerDraftType.Edit }
        val html = if (since != null && (sent.htmlText != null || since.htmlText != null)) {
            listOf(sent, since).filter { it.plainText.isNotEmpty() }.joinToString("<br>") { it.htmlText ?: TextUtils.htmlEncode(it.plainText) }
        } else {
            sent.htmlText
        }
        val draft = sent.copy(
            plainText = listOfNotNull(sent, since).filter { it.plainText.isNotEmpty() }.joinToString("\n") { it.plainText },
            htmlText = html,
        )
        applyDraft(draft, markdownTextEditorState, richTextEditorState)
    }

    private suspend fun applyDraft(
        draft: ComposerDraft,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
    ) {
        val htmlText = draft.htmlText
        val markdownText = draft.plainText
        if (htmlText != null) {
            showTextFormatting = true
            setText(htmlText, markdownTextEditorState, richTextEditorState, requestFocus = true)
        } else {
            showTextFormatting = false
            setText(markdownText, markdownTextEditorState, richTextEditorState, requestFocus = true)
        }
        when (val draftType = draft.draftType) {
            ComposerDraftType.NewMessage -> messageComposerContext.composerMode = MessageComposerMode.Normal
            is ComposerDraftType.Edit -> messageComposerContext.composerMode = MessageComposerMode.Edit(
                eventOrTransactionId = draftType.eventId.toEventOrTransactionId(),
                content = htmlText ?: markdownText
            )
            is ComposerDraftType.Reply -> {
                messageComposerContext.composerMode = MessageComposerMode.Reply(
                    replyToDetails = InReplyToDetails.Loading(draftType.eventId),
                    // I guess it's fine to always render the image when restoring a draft
                    hideImage = false
                )
                timelineController.invokeOnCurrentTimeline {
                    val replyToDetails = loadReplyDetails(draftType.eventId).map(permalinkParser)
                    messageComposerContext.composerMode = MessageComposerMode.Reply(
                        replyToDetails = replyToDetails,
                        // I guess it's fine to always render the image when restoring a draft
                        hideImage = false
                    )
                }
            }
        }
    }

    private fun createDraftFromState(
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
    ): ComposerDraft? {
        val message = currentComposerMessage(markdownTextEditorState, richTextEditorState, withMentions = false)
        val draftType = when (val mode = messageComposerContext.composerMode) {
            is MessageComposerMode.Attachment,
            is MessageComposerMode.Normal -> ComposerDraftType.NewMessage
            is MessageComposerMode.Edit -> {
                mode.eventOrTransactionId.eventId?.let { eventId -> ComposerDraftType.Edit(eventId) }
            }
            is MessageComposerMode.Reply -> ComposerDraftType.Reply(mode.eventId)
            is MessageComposerMode.EditCaption -> {
                // TODO Need a new type to save caption in the SDK
                null
            }
        }
        return if (draftType == null || message.markdown.isBlank()) {
            null
        } else {
            ComposerDraft(
                draftType = draftType,
                htmlText = message.html,
                plainText = message.markdown,
            )
        }
    }

    private fun currentComposerMessage(
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
        withMentions: Boolean,
    ): Message {
        return if (showTextFormatting) {
            val html = richTextEditorState.messageHtml
            val markdown = richTextEditorState.messageMarkdown
            val mentions = richTextEditorState.mentionsState
                .takeIf { withMentions }
                ?.let { state ->
                    buildList {
                        if (state.hasAtRoomMention) {
                            add(IntentionalMention.Room)
                        }
                        for (userId in state.userIds) {
                            add(IntentionalMention.User(UserId(userId)))
                        }
                    }
                }
                .orEmpty()
            Message(html = html, markdown = markdown, intentionalMentions = mentions)
        } else {
            val markdown = markdownTextEditorState.getMessageMarkdown(mentionLinkBuilder)
            val mentions = if (withMentions) {
                markdownTextEditorState.getMentions()
            } else {
                emptyList()
            }
            Message(html = null, markdown = markdown, intentionalMentions = mentions)
        }
    }

    private fun CoroutineScope.toggleTextFormatting(
        enabled: Boolean,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState
    ) = launch {
        showTextFormatting = enabled
        if (showTextFormatting) {
            val markdown = markdownTextEditorState.getMessageMarkdown(mentionLinkBuilder)
            richTextEditorState.setMarkdown(markdown)
            richTextEditorState.requestFocus()
            analyticsService.captureInteraction(Interaction.Name.MobileRoomComposerFormattingEnabled)
        } else {
            val markdown = richTextEditorState.messageMarkdown
            val markdownWithMentions = pillificationHelper.pillify(markdown, false)
            markdownTextEditorState.text.update(markdownWithMentions, true)
            // Give some time for the focus of the previous editor to be cleared
            delay(100)
            markdownTextEditorState.requestFocusAction()
        }
    }

    private fun CoroutineScope.setMode(
        newComposerMode: MessageComposerMode,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
    ) = launch {
        val currentComposerMode = messageComposerContext.composerMode
        when (newComposerMode) {
            is MessageComposerMode.Edit -> {
                if (currentComposerMode.isEditing.not()) {
                    val draft = createDraftFromState(markdownTextEditorState, richTextEditorState)
                    updateDraft(draft, isVolatile = true).join()
                }
                setText(newComposerMode.content, markdownTextEditorState, richTextEditorState, requestFocus = true)
            }
            is MessageComposerMode.EditCaption -> {
                if (currentComposerMode.isEditing.not()) {
                    val draft = createDraftFromState(markdownTextEditorState, richTextEditorState)
                    updateDraft(draft, isVolatile = true).join()
                }
                setText(newComposerMode.content, markdownTextEditorState, richTextEditorState, requestFocus = true)
            }
            MessageComposerMode.Normal,
            MessageComposerMode.Attachment,
            is MessageComposerMode.Reply -> {
                if (currentComposerMode is MessageComposerMode.Reply) {
                    val mediaSources = currentComposerMode.replyToDetails.content()?.mediaSources() ?: return@launch
                    val contentValidationState = contentValidationCache[currentComposerMode.replyToDetails.eventId()]
                    contentScannerService.scan(mediaSources, contentValidationState)
                }
                // When coming from edit, just clear the composer as it'd be weird to reset a volatile draft in this scenario.
                if (currentComposerMode.isEditing) {
                    setText("", markdownTextEditorState, richTextEditorState)
                }
            }
        }
        messageComposerContext.composerMode = newComposerMode
    }

    private suspend fun resetComposer(
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
        fromEdit: Boolean,
    ) {
        // Use the volatile draft only when coming from edit mode otherwise.
        val draft = draftService.loadDraft(
            roomId = room.roomId,
            threadRoot = threadRoot,
            isVolatile = true
        ).takeIf { fromEdit }
        if (draft != null) {
            applyDraft(draft, markdownTextEditorState, richTextEditorState)
        } else {
            setText("", markdownTextEditorState, richTextEditorState)
            messageComposerContext.composerMode = MessageComposerMode.Normal
        }
    }

    private suspend fun setText(
        content: String,
        markdownTextEditorState: MarkdownTextEditorState,
        richTextEditorState: RichTextEditorState,
        requestFocus: Boolean = false,
    ) {
        if (showTextFormatting) {
            richTextEditorState.setHtml(content)
            if (requestFocus) {
                richTextEditorState.requestFocus()
            }
        } else {
            if (content.isEmpty()) {
                markdownTextEditorState.selection = IntRange.EMPTY
            }
            val pillifiedContent = pillificationHelper.pillify(content, false)
            markdownTextEditorState.text.update(pillifiedContent, true)
            if (requestFocus) {
                markdownTextEditorState.requestFocusAction()
            }
        }
    }
}

private fun InReplyToDetails.senderId(): UserId? = (this as? InReplyToDetails.Ready)?.senderId
