/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.assistant

import androidx.compose.runtime.Composable
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog

/** Asks before the server gets to read messages of encrypted chats. */
@Composable
fun ServerAssistantDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmationDialog(
        title = "Translate and sum up on the server?",
        content = "Telemat sends the messages you choose to its own server, where a language model works on them. " +
            "There they are not end-to-end encrypted.\n\n" +
            "Only what you ask for is sent: a message you translate, or the unread messages you want to catch up on. " +
            "The server doesn't keep them, and no other company gets them.\n\n" +
            "You can turn this off any time in Settings.",
        submitText = "Turn on",
        onSubmitClick = onConfirm,
        onDismiss = onDismiss,
    )
}
