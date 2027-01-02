/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.fixtures

import android.net.Uri
import io.element.android.features.messages.impl.AnonymousViewing
import io.element.android.features.messages.impl.attachments.tray.AttachmentsSender
import io.element.android.features.messages.impl.attachments.tray.ComposerAttachments
import io.element.android.features.messages.impl.attachments.video.VideoCompressionPresetSelector
import io.element.android.features.messages.impl.attachments.video.VideoMetadataExtractor
import io.element.android.features.messages.impl.telemat.Assistant
import io.element.android.features.messages.impl.telemat.AssistantLanguages
import io.element.android.features.messages.impl.telemat.ChatBirthday
import io.element.android.features.messages.impl.telemat.ChatName
import io.element.android.features.messages.impl.telemat.ChatWallpaper
import io.element.android.features.messages.impl.telemat.DeletedMessages
import io.element.android.features.messages.impl.telemat.DeliveryRetry
import io.element.android.features.messages.impl.telemat.MessageReminders
import io.element.android.features.messages.impl.telemat.PersonChats
import io.element.android.features.messages.impl.telemat.QuickReplies
import io.element.android.features.messages.impl.telemat.SendUndo
import io.element.android.features.messages.impl.telemat.TelematChat
import io.element.android.features.messages.impl.voicemessages.transcription.VoiceTranscriber
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.test.FakeHomeserverTokens
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.mediaupload.api.MediaSenderRoomFactory
import io.element.android.libraries.mediaupload.test.FakeMediaOptimizationConfigProvider
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import okhttp3.OkHttpClient
import java.io.File

internal fun TestScope.anAnonymousViewing(
    room: JoinedRoom,
    sessionPreferencesStore: SessionPreferencesStore = InMemorySessionPreferencesStore(),
) = AnonymousViewing(
    room = room,
    sessionPreferencesStore = sessionPreferencesStore,
    sessionCoroutineScope = backgroundScope,
)

internal fun TestScope.aVoiceTranscriber(
    room: JoinedRoom,
    client: FakeMatrixClient = FakeMatrixClient(),
) = VoiceTranscriber(
    sessionId = client.sessionId,
    sessionStore = InMemorySessionStore(),
    mediaLoader = client.matrixMediaLoader,
    dispatchers = testCoroutineDispatchers(),
    homeserverTokens = FakeHomeserverTokens(),
    room = room,
    client = client,
    appPreferencesStore = InMemoryAppPreferencesStore(),
    okHttpClient = OkHttpClient(),
)

internal fun TestScope.someComposerAttachments() = ComposerAttachments(
    context = mockk(relaxed = true) {
        every { cacheDir } returns File(System.getProperty("java.io.tmpdir"), "composer-attachments")
        // Nothing to copy from.
        every { contentResolver.openInputStream(any()) } returns null
    },
    dispatchers = testCoroutineDispatchers(useUnconfinedTestDispatcher = true),
)

internal fun TestScope.anAttachmentsSender(
    attachments: ComposerAttachments,
    snackbarDispatcher: SnackbarDispatcher = SnackbarDispatcher(),
    client: FakeMatrixClient = FakeMatrixClient(),
    mediaSenderRoomFactory: MediaSenderRoomFactory = MediaSenderRoomFactory { _, _ -> lambdaError() },
    maxUploadSize: Long = Long.MAX_VALUE,
) = AttachmentsSender(
    attachments = attachments,
    client = client,
    mediaSenderRoomFactory = mediaSenderRoomFactory,
    mediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(),
    maxUploadSizeProvider = { Result.success(maxUploadSize) },
    videoMetadataExtractorFactory = object : VideoMetadataExtractor.Factory {
        override fun create(uri: Uri) = mockk<VideoMetadataExtractor>(relaxed = true) {
            every { getSize() } returns Result.failure(Exception("No size"))
        }
    },
    videoCompressionPresetSelector = VideoCompressionPresetSelector(),
    outgoingFiles = OutgoingFiles(File(System.getProperty("java.io.tmpdir"))),
    snackbarDispatcher = snackbarDispatcher,
    dispatchers = testCoroutineDispatchers(useUnconfinedTestDispatcher = true),
    sessionCoroutineScope = this,
)

internal fun TestScope.aTelematChat(
    room: JoinedRoom,
    client: FakeMatrixClient = FakeMatrixClient(sessionCoroutineScope = backgroundScope),
    snackbarDispatcher: SnackbarDispatcher = SnackbarDispatcher(),
) = TelematChat(
    reminders = MessageReminders(client, room, snackbarDispatcher, mockk(relaxed = true)),
    undoSend = SendUndo(client, room, snackbarDispatcher),
    assistant = Assistant(
        sessionId = client.sessionId,
        sessionStore = InMemorySessionStore(),
        dispatchers = testCoroutineDispatchers(),
        homeserverTokens = FakeHomeserverTokens(),
        room = room,
        client = client,
        assistantLanguages = AssistantLanguages(),
        okHttpClient = OkHttpClient(),
    ),
    delivery = DeliveryRetry(client, room, snackbarDispatcher),
    person = PersonChats(client, room, FakeDateFormatter(), FakeRoomLatestEventFormatter()),
    quickReplies = QuickReplies(client, snackbarDispatcher),
    deletedMessages = DeletedMessages(client, room, snackbarDispatcher),
    wallpaper = ChatWallpaper(client, room, ChatBirthday(client, room, snackbarDispatcher, mockk())),
    birthday = ChatBirthday(client, room, snackbarDispatcher, mockk()),
    name = ChatName(client, room, snackbarDispatcher),
)
