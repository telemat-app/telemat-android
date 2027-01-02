/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.libraries.matrix.api.telemat.chatPlace
import io.element.android.libraries.matrix.ui.people.MessengerBadge
import io.element.android.libraries.matrix.ui.people.OwnAccountBadge

/** Where the open chat is, e.g. "WhatsApp" or "Instagram as @anna"; null for Matrix. */
@Composable
internal fun PersonChats.place(): String? {
    val account by account.collectAsState(null)
    return network?.let { chatPlace(it, account) }
}

/** What the empty message box says: where the message goes, which can be one of several chats with the person. */
@Composable
internal fun PersonChats.composerHint(): String? {
    val account by account.collectAsState(null)
    return network?.let { account?.let { own -> "Message as ${own.label}" } ?: "Message on $it" }
}

/** The line under an open chat's name: where it is, then the phone number or description. */
@Composable
internal fun placeAndDetails(details: String?): String? =
    listOfNotNull(LocalTelematChat.current?.person?.place(), details).joinToString(" · ").ifEmpty { null }

/** An open chat's avatar with its messenger's logo, and with which of the user's accounts it's from if there are several. */
@Composable
internal fun MessengerAvatar(avatar: @Composable () -> Unit) {
    val person = LocalTelematChat.current?.person
    val network = person?.network
    if (network == null) {
        avatar()
        return
    }
    val account by person.account.collectAsState(null)
    Box {
        avatar()
        MessengerBadge(name = network, size = BADGE, modifier = Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp))
        account?.let {
            OwnAccountBadge(account = it, size = BADGE, modifier = Modifier.align(Alignment.BottomEnd).offset(x = 7.dp - BADGE, y = 3.dp))
        }
    }
}

private val BADGE = 16.dp
