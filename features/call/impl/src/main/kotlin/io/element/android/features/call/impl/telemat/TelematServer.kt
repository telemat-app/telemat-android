/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TRANSCRIBE_PATH = "/_synapse/client/stt/transcribe"
private const val ASSISTANT_PATH = "/_synapse/client/telemat"

/** What the homeserver does for calls: speech to text, and summaries where it has a language model. */
class TelematServer(
    private val client: MatrixClient,
    private val homeserverTokens: HomeserverTokens,
    okHttpClient: OkHttpClient,
) {
    private val httpClient = okHttpClient.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()

    suspend fun transcribe(wav: ByteArray): String =
        request(TRANSCRIBE_PATH, wav.toRequestBody("audio/wav".toMediaType())).getString("text").trim()

    /** The languages summaries can be in; none when the server has no language model. */
    suspend fun assistantLanguages(): List<String> {
        val languages = request("$ASSISTANT_PATH/assistant", null).optJSONArray("languages") ?: JSONArray()
        return List(languages.length()) { languages.getString(it) }
    }

    suspend fun summarizeCall(lines: List<CallLine>, languages: List<String>): String {
        val picked = client.telemat.settings.load().assistantLanguage
        val messages = JSONArray(lines.map { JSONObject().put("sender", it.name).put("text", it.text) })
        val body = JSONObject()
            .put("messages", messages)
            .put("kind", "call")
            .put("to", listOf(picked, Locale.getDefault().language).firstOrNull { it in languages } ?: "en")
        return request("$ASSISTANT_PATH/summary", body.toString().toRequestBody("application/json".toMediaType())).getString("text")
    }

    private suspend fun request(path: String, body: RequestBody?): JSONObject {
        val (code, answer) = homeserverTokens.withAccessToken(client.sessionId) { token ->
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(client.homeserverUrl.trimEnd('/') + path)
                    .header("Authorization", "Bearer $token")
                    .apply { if (body != null) post(body) }
                    .build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        check(code in 200..299) { "HTTP $code: ${answer.take(200)}" }
        return JSONObject(answer)
    }
}
