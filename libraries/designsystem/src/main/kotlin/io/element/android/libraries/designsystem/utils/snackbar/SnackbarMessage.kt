/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.utils.snackbar

import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * A message to be displayed in a [Snackbar].
 * @param messageResId The message to be displayed.
 * @param duration The duration of the message. The default value is [SnackbarDuration.Short].
 * @param actionResId The action text to be displayed. The default value is `null`.
 * @param isDisplayed Used to track if the current message is already displayed or not.
 * @param id The unique identifier of the message. The default value is a random long.
 * @param action The action to be performed when the action is clicked.
 * @param text The message itself, in place of [messageResId], for texts that aren't resources.
 * @param actionText The action's text itself, in place of [actionResId].
 */
data class SnackbarMessage(
    @StringRes val messageResId: Int,
    val duration: SnackbarDuration = SnackbarDuration.Short,
    @StringRes val actionResId: Int? = null,
    val isDisplayed: AtomicBoolean = AtomicBoolean(false),
    val id: Long = Random.nextLong(),
    val action: () -> Unit = {},
    val text: String? = null,
    val actionText: String? = null,
) {
    /** A [text] with a way to undo what it says, longer on screen, as there's something to decide. */
    constructor(text: String, onUndo: (() -> Unit)? = null) : this(
        messageResId = 0,
        duration = if (onUndo == null) SnackbarDuration.Short else SnackbarDuration.Long,
        action = onUndo ?: {},
        text = text,
        actionText = "Undo".takeIf { onUndo != null },
    )
}
