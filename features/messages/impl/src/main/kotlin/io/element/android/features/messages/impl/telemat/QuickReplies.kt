/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The texts the user sends often. */
@SingleIn(RoomScope::class)
@Inject
class QuickReplies(
    private val client: MatrixClient,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    private val settings = client.telemat.settings
    val all: Flow<List<String>> = settings.flow.map { it.quickReplies }.distinctUntilChanged()
    val isShown = MutableStateFlow(false)

    /** Those a text after "/" can mean. */
    fun matching(query: String): List<String> =
        settings.flow.value.quickReplies.filter { it.contains(query.trim(), ignoreCase = true) }

    fun add(text: String) = change { if (text in it) it else it + text }

    fun delete(text: String) {
        val index = settings.flow.value.quickReplies.indexOf(text)
        if (index < 0) return
        change(
            onDone = {
                snackbarDispatcher.post(
                    SnackbarMessage("Quick reply deleted") {
                        change { if (text in it) it else it.take(index) + text + it.drop(index) }
                    }
                )
            },
        ) { it - text }
    }

    private fun change(onDone: () -> Unit = {}, edit: (List<String>) -> List<String>) {
        client.sessionCoroutineScope.launch {
            settings.changeQuickReplies(edit)
                .onSuccess { onDone() }
                .onFailure { snackbarDispatcher.post(SnackbarMessage("That didn't work. Are you online?")) }
        }
    }
}
