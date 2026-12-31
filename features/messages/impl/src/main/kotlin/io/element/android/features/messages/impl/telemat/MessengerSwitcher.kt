/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.matrix.ui.people.MessengerBadge

/** The messenger of the open chat, to change to the person's others; nothing when there's just this one. */
@Composable
internal fun MessengerSwitcher(person: PersonChats) {
    val chats by person.chats.collectAsState(emptyList())
    if (chats.isEmpty()) return
    val network = person.network
    IconButton(
        onClick = { person.isChoosing.value = true },
        modifier = Modifier.semantics { contentDescription = "${network ?: "Matrix"}, change messenger" },
    ) {
        Box {
            MessengerBadge(name = network, size = 26.dp)
            val waiting = chats.filter { it.roomId != person.roomId }.mapNotNull { it.unread }
            if (waiting.isNotEmpty()) {
                UnreadIndicatorAtom(
                    count = null,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-4).dp),
                    color = if (waiting.any { it.isHighlighted }) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                )
            }
        }
    }
}
