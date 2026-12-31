/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.fixtures

import io.element.android.features.messages.impl.AnonymousViewing
import io.element.android.features.messages.impl.voicemessages.transcription.VoiceTranscriber
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.test.FakeHomeserverTokens
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import okhttp3.OkHttpClient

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
