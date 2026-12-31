/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import androidx.compose.runtime.Composable
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.matrix.api.telemat.UndoSend

enum class UndoSendOption(val undoSend: UndoSend, private val text: String) : DropdownOption {
    Bridged(UndoSend.Bridged, "Other messengers"),
    All(UndoSend.All, "All chats"),
    Off(UndoSend.Off, "Off");

    @Composable
    override fun getText(): String = text

    companion object {
        fun of(undoSend: UndoSend) = entries.first { it.undoSend == undoSend }
    }
}
