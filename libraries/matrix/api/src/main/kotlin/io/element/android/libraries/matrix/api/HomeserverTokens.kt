/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api

import io.element.android.libraries.matrix.api.core.SessionId

/**
 * Telemat: the user's access token, for the requests the SDK doesn't make: the homeserver's extra APIs (the bridges'
 * logins, transcripts...) and a few Matrix endpoints. Where the sign-in is MAS the token lasts minutes, and the SDK
 * renews it only when one of its own requests finds it run out.
 */
interface HomeserverTokens {
    /**
     * The session's current access token, or null without a session.
     *
     * @param renew whether to have the SDK renew it first, after the homeserver turned it down (HTTP 401).
     */
    suspend fun accessToken(sessionId: SessionId, renew: Boolean = false): String?
}

/**
 * Makes a request with the session's access token, and once more with a renewed one if the homeserver turns it down.
 *
 * @param request makes the request with the token given, and returns its HTTP status with its result.
 */
suspend fun <T> HomeserverTokens.withAccessToken(sessionId: SessionId, request: suspend (token: String) -> Pair<Int, T>): Pair<Int, T> {
    val token = accessToken(sessionId) ?: error("No session")
    val first = request(token)
    if (first.first != 401) return first
    val renewed = accessToken(sessionId, renew = true)?.takeIf { it != token } ?: return first
    return request(renewed)
}
