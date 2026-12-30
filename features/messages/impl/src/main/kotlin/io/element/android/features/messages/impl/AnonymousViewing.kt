/*
 * Copyright (c) 2026 Seva.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.ReceiptType
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Reading an open chat without telling anyone: no read receipt, no read marker and no typing notice is sent, and the chat stays unread.
 *
 * It lasts until the chat is closed, or until the user does something others can see in it, which marks it as read as usual.
 */
@SingleIn(RoomScope::class)
@Inject
class AnonymousViewing(
    private val room: JoinedRoom,
    private val sessionPreferencesStore: SessionPreferencesStore,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) {
    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    fun start() {
        _isActive.value = true
    }

    /** Ends it, if it was on, and marks the chat as read. */
    fun end() {
        if (!_isActive.compareAndSet(expect = true, update = false)) return
        sessionCoroutineScope.launch {
            val isPublic = sessionPreferencesStore.isSendPublicReadReceiptsEnabled().first()
            room.setUnreadFlag(isUnread = false)
            room.liveTimeline.markAsRead(if (isPublic) ReceiptType.READ else ReceiptType.READ_PRIVATE)
        }
    }
}
