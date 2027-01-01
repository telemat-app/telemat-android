/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.util

import io.element.android.libraries.core.extensions.runCatchingExceptions
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.Client
import java.net.HttpURLConnection
import java.net.URL

/**
 * A request to the homeserver that the SDK has no call for: a GET, or with a [body] a POST, unless the [method]
 * is given. Returns the status, and the
 * response if it succeeded.
 */
internal suspend fun Client.request(
    path: String,
    body: JSONObject? = null,
    method: String = if (body == null) "GET" else "POST",
): Pair<Int, JSONObject?> {
    val url = URL(homeserver().trimEnd('/') + path)
    fun send(): Pair<Int, JSONObject?> {
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer ${session().accessToken}")
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = connection.responseCode
            code to if (code == 200) JSONObject(connection.inputStream.bufferedReader().use { it.readText() }) else null
        } finally {
            connection.disconnect()
        }
    }
    val result = send()
    if (result.first != 401) return result
    // Where the sign-in is MAS the token lasts minutes: a request of the SDK's renews it.
    runCatchingExceptions { requestOpenidToken() }
    return send()
}
