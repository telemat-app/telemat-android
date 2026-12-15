/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClientProvider
import io.element.android.libraries.matrix.api.core.SessionId

/** The tokens of the SDK's clients: the SDK keeps the current one, renewed as it finds it run out. */
@ContributesBinding(AppScope::class)
class DefaultHomeserverTokens(
    private val clientProvider: Lazy<MatrixClientProvider>,
) : HomeserverTokens {
    override suspend fun accessToken(sessionId: SessionId, renew: Boolean): String? {
        val client = clientProvider.value.getOrRestore(sessionId).getOrNull() as? RustMatrixClient ?: return null
        if (renew) {
            // Any request of the SDK's that needs the token renews it when the homeserver turns it down.
            runCatchingExceptions { client.innerClient.requestOpenidToken() }
        }
        return runCatchingExceptions { client.innerClient.session().accessToken }.getOrNull()
    }
}
