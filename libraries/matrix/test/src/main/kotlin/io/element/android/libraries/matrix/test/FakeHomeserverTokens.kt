/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test

import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.SessionId

class FakeHomeserverTokens(
    private val accessTokenResult: (SessionId, Boolean) -> String? = { _, _ -> null },
) : HomeserverTokens {
    override suspend fun accessToken(sessionId: SessionId, renew: Boolean): String? = accessTokenResult(sessionId, renew)
}
