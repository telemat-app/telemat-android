/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.network

import dev.zacsweers.metro.Inject
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.withAccessToken
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Telemat: reads what the SDK has no call for from the user's homeserver. */
@Inject
class HomeserverApi(
    private val sessionStore: SessionStore,
    private val homeserverTokens: HomeserverTokens,
    private val httpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
) {
    class HttpException(val code: Int, message: String) : Exception(message)

    /**
     * Makes a GET request as the user.
     *
     * @param path the path after the homeserver's address, with what it's made of already encoded.
     * @param query the parameters, without those that are null.
     * @throws HttpException when the homeserver answers with an error.
     */
    suspend fun get(sessionId: SessionId, path: String, query: Map<String, Any?> = emptyMap()): JSONObject {
        val session = sessionStore.getSession(sessionId.value) ?: error("No session")
        val url = (session.homeserverUrl.trimEnd('/') + path).toHttpUrl().newBuilder()
            .apply { query.forEach { (name, value) -> if (value != null) addQueryParameter(name, value.toString()) } }
            .build()
        val (code, body) = homeserverTokens.withAccessToken(sessionId) { token ->
            withContext(dispatchers.io) {
                val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        if (code !in 200..299) throw HttpException(code, "HTTP $code: ${body.take(200)}")
        return JSONObject(body)
    }
}
