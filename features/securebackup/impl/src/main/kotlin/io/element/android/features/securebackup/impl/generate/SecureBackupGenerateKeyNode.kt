/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.securebackup.impl.generate

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.securebackup.api.SecureBackupRecoveryKeyEntryPoint
import io.element.android.features.securebackup.impl.tools.RecoveryKeyPasswordManager
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.launch

@ContributesNode(SessionScope::class)
@AssistedInject
class SecureBackupGenerateKeyNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    presenterFactory: SecureBackupGenerateKeyPresenter.Factory,
    private val passwordManager: RecoveryKeyPasswordManager,
    private val matrixClient: MatrixClient,
) : Node(buildContext, plugins = plugins) {
    data class Inputs(
        val isReplacingExistingKey: Boolean,
        val doneButtonText: Int,
    ) : NodeInputs

    private val inputs = inputs<Inputs>()
    private val callback: SecureBackupRecoveryKeyEntryPoint.Callback = callback()
    private val presenter = presenterFactory.create(inputs.isReplacingExistingKey)

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        val activity = LocalActivity.current
        val coroutineScope = rememberCoroutineScope()
        SecureBackupGenerateKeyView(
            state = state,
            doneButtonText = inputs.doneButtonText,
            onDone = callback::onDone,
            onBackClick = ::navigateUp,
            onSaveInPasswordManager = { onUnavailable ->
                coroutineScope.launch {
                    when (activity?.let { passwordManager.save(it, matrixClient.sessionId, state.recoveryKey) }) {
                        RecoveryKeyPasswordManager.SaveResult.Saved -> state.eventSink(SecureBackupGenerateKeyEvent.ConfirmSaved)
                        RecoveryKeyPasswordManager.SaveResult.Cancelled -> Unit
                        RecoveryKeyPasswordManager.SaveResult.Unavailable,
                        null -> onUnavailable()
                    }
                }
            },
            modifier = modifier,
        )
    }
}
