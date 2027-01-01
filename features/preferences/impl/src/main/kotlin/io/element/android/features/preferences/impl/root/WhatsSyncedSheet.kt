/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text

/** The same as on the web (TelematWhatsSynced.tsx), but for what's only on this device. */
private val WHATS_SYNCED = listOf(
    "On all your devices" to "Chats and messages, what you've read, pinned, muted and archived chats, the text you're writing, scheduled messages " +
        "with their files, reminders, quick replies, people you joined into one, quiet hours, copies of deleted messages, and the settings for " +
        "undo, photo groups, transcription and translation.",
    "With your other messengers" to "Messages, replies, reactions, edits and deletions go both ways, as far as the messenger allows it, and so " +
        "does what you've read. Pinning and archiving go both ways with Telegram and WhatsApp.",
    "Only in Telemat" to "Your other messengers never learn about reminders, drafts, quick replies, translations, or copies of deleted messages. " +
        "A scheduled message reaches them when it's sent. A chat you remove from Telemat stays there; one deleted there is kept here, in " +
        "Archived chats (not yet with Signal).",
    "Only on this device" to "Photos and files you attached but haven't sent, until the app is closed. Theme, colour, text size, upload " +
        "quality and screen lock.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WhatsSyncedSheet(onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = "What's synced", style = ElementTheme.typography.fontHeadingSmMedium)
            WHATS_SYNCED.forEach { (title, text) ->
                Column {
                    Text(text = title, style = ElementTheme.typography.fontBodyLgMedium)
                    Text(text = text, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary)
                }
            }
        }
    }
}
