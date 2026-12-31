/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.notifications

import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.ALL_CHATS
import io.element.android.libraries.matrix.api.telemat.isQuiet
import io.element.android.libraries.matrix.api.timeline.item.event.EventType
import io.element.android.libraries.push.impl.notifications.model.InviteNotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableEvent
import io.element.android.libraries.push.impl.notifications.model.NotifiableMessageEvent
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.seconds

/** Which events don't notify now, as their chats are outside the hours set for them. Calls and invites always do. */
@Inject
class QuietHours(
    private val matrixClientProvider: MatrixClientProvider,
    private val clock: SystemClock,
) {
    suspend fun withoutQuiet(events: List<NotifiableEvent>): List<NotifiableEvent> {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.epochMillis()), ZoneId.systemDefault())
        return events.filterNot { event ->
            event !is InviteNotifiableEvent &&
                (event as? NotifiableMessageEvent)?.type != EventType.RTC_NOTIFICATION &&
                isQuiet(event, time)
        }
    }

    private suspend fun isQuiet(event: NotifiableEvent, time: LocalDateTime): Boolean {
        val client = matrixClientProvider.getOrRestore(event.sessionId).getOrNull() ?: return false
        val hours = client.telemat.settings.load().notifyHours
        if (hours.isEmpty()) return false
        val spaces = if (hours.keys == setOf(ALL_CHATS)) emptySet() else spacesOf(client, event.roomId)
        return hours.isQuiet(spaces, time)
    }

    /** The spaces a chat is in, also through others. */
    private suspend fun spacesOf(client: MatrixClient, roomId: RoomId): Set<String> {
        // They're only known once this is, which takes a moment after the app was started by a push.
        withTimeoutOrNull(3.seconds) { client.spaceService.topLevelSpacesFlow.first() }
        val spaces = mutableSetOf<String>()
        val unvisited = ArrayDeque(listOf(roomId))
        while (unvisited.isNotEmpty()) {
            val parents = client.spaceService.joinedParents(unvisited.removeFirst()).getOrDefault(emptyList())
            for (parent in parents) if (spaces.add(parent.roomId.value)) unvisited += parent.roomId
        }
        return spaces
    }
}
