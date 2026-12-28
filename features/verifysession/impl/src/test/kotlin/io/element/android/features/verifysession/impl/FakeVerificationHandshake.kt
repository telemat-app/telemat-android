/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl

import io.element.android.features.verifysession.api.VerificationHandshake
import io.element.android.libraries.matrix.api.core.FlowId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

class FakeVerificationHandshake : VerificationHandshake {
    val shown = mutableListOf<FlowId>()
    val status = MutableSharedFlow<VerificationHandshake.Status>(replay = 1)

    override fun start() = Unit
    override fun onShown(flowId: FlowId) {
        shown.add(flowId)
    }
    override fun outgoingStatus(): Flow<VerificationHandshake.Status> = status
}
