/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.api

import io.element.android.libraries.matrix.api.core.FlowId
import kotlinx.coroutines.flow.Flow

/**
 * Lets the user's devices know whether a request to verify one of them is really displayed on another, Telemat for Android
 * and the web alike. With other apps nothing is ever answered, and a verification goes on as without it.
 */
interface VerificationHandshake {
    /** Starts answering the checks of the other devices, for the session's life. */
    fun start()

    /** The incoming request is on the screen. */
    fun onShown(flowId: FlowId)

    /**
     * What is known about the current request to verify this device. While it's collected, the other devices are asked about the
     * request, which is sent again when one of them says it didn't get it.
     */
    fun outgoingStatus(): Flow<Status>

    /**
     * @property shownOn the names of the devices which display the request.
     * @property noAnswer whether no device has displayed it for a while.
     */
    data class Status(val shownOn: List<String>, val noAnswer: Boolean)
}
