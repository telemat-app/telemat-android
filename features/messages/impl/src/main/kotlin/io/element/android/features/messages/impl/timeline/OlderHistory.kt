/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline

import androidx.compose.runtime.Immutable
import io.element.android.features.preferences.impl.accounts.Backfill
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.features.preferences.impl.accounts.BridgeApi
import io.element.android.features.preferences.impl.accounts.NETWORKS
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber

// The bridges' bots, which create the rooms of the chats they bridge, e.g. @whatsappbot:server.
private val BRIDGE_BOT = Regex("^@(telegram|whatsapp|signal|instagram|messenger)bot:")

/**
 * What the start of a bridged chat says about its older messages, which its bridge is asked for when the user scrolls
 * up to there: so it's clear whether more of the chat is coming or that it's all there.
 */
@Immutable
sealed interface OlderHistoryState {
    val network: String

    data class Loading(override val network: String) : OlderHistoryState
    data class Done(override val network: String) : OlderHistoryState
    data class Unsupported(override val network: String) : OlderHistoryState
    data class Failed(override val network: String, val message: String) : OlderHistoryState
}

/**
 * Asks the bridge of a chat for older messages, put before the oldest one there. The timeline doesn't look before the
 * start of a chat once it got there, so when the bridge brings some, the start is opened again for the timeline to
 * page them in; failing that, the chat's cached messages are forgotten and the timeline loads them all again.
 */
class OlderHistory(
    private val room: JoinedRoom,
    private val sessionStore: SessionStore,
    private val homeserverTokens: HomeserverTokens,
) {
    private val _state = MutableStateFlow<OlderHistoryState?>(null)
    val state: StateFlow<OlderHistoryState?> = _state

    /** The bridge of the chat and its messenger's name, from the bot that created it; null for a Matrix chat. */
    fun network(creators: List<UserId>): Pair<String, String>? {
        val bridge = creators.firstNotNullOfOrNull { BRIDGE_BOT.find(it.value)?.groupValues?.get(1) } ?: return null
        return NETWORKS.firstOrNull { it.first == bridge }
    }

    /** Returns whether the timeline should paginate backwards, to bring in the older messages now there. */
    suspend fun load(creators: List<UserId>): Boolean {
        val (bridge, name) = network(creators) ?: return false
        var paginate = false
        val current = _state.value
        // Once a chat is known to be whole, or the bridge can't, there's nothing to ask until the chat is opened again.
        if (current is OlderHistoryState.Loading || current is OlderHistoryState.Done || current is OlderHistoryState.Unsupported) return false
        val session = sessionStore.getSession(room.sessionId.value) ?: return false
        _state.value = OlderHistoryState.Loading(name)
        val result = runCatching { BridgeApi(BridgeAccess(session.homeserverUrl, room.sessionId, homeserverTokens)).backfill(bridge, room.roomId.value) }
        _state.value = result.fold(
            onSuccess = { backfill ->
                when (backfill) {
                    Backfill.More -> {
                        // The older messages come in above the others like any; reloading the chat is only the fallback.
                        if (room.reopenTimelineStart().getOrDefault(false)) {
                            paginate = true
                        } else {
                            room.clearEventCache().onFailure { Timber.w(it, "Couldn't reload ${room.roomId} after a backfill") }
                        }
                        null
                    }
                    Backfill.Done -> OlderHistoryState.Done(name)
                    Backfill.Unsupported -> OlderHistoryState.Unsupported(name)
                }
            },
            onFailure = { OlderHistoryState.Failed(name, it.message.orEmpty()) },
        )
        return paginate
    }
}
