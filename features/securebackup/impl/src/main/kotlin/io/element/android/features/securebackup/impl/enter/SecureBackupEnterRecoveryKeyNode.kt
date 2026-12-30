/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.securebackup.impl.enter

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.securebackup.impl.tools.RecoveryKeyPasswordManager
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient

@ContributesNode(SessionScope::class)
@AssistedInject
class SecureBackupEnterRecoveryKeyNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: SecureBackupEnterRecoveryKeyPresenter,
    private val passwordManager: RecoveryKeyPasswordManager,
    private val matrixClient: MatrixClient,
) : Node(buildContext, plugins = plugins) {
    interface Callback : Plugin {
        fun onEnterRecoveryKeySuccess()
    }

    private val callback: Callback = callback()

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        val activity = LocalActivity.current
        // Offered on its own once: whoever saved the key in a password manager only has to confirm.
        var isOffered by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (isOffered || activity == null) return@LaunchedEffect
            isOffered = true
            passwordManager.find(activity, matrixClient.sessionId)?.let { recoveryKey ->
                state.recoveryKey.setTextAndPlaceCursorAtEnd(recoveryKey)
                state.eventSink(SecureBackupEnterRecoveryKeyEvent.Submit)
            }
        }
        SecureBackupEnterRecoveryKeyView(
            state = state,
            modifier = modifier,
            onSuccess = callback::onEnterRecoveryKeySuccess,
            onBackClick = ::navigateUp,
        )
    }
}
