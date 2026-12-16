/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.feedback

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private enum class Kind(val id: String, val label: String, val placeholder: String) {
    Bug("bug", "Report a bug", "What happened, and what did you expect?"),
    Idea("idea", "Suggest a feature", "What would you like Telemat to do?"),
}

/** A bug report or an idea, sent to the people who run Telemat: kept by the homeserver and posted to its admins. */
@Composable
fun FeedbackDialog(access: BridgeAccess, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf(Kind.Bug) }
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(false) }

    if (sent) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Thank you!") },
            text = { Text("It was sent to the people who run Telemat.") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Feedback") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kind.entries.forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k }, label = { Text(k.label) })
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(kind.placeholder) },
                    minLines = 5,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && text.isNotBlank(),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
                        runCatching { send(access, kind.id, text.trim(), version.orEmpty()) }
                            .onSuccess { sent = true }
                            .onFailure { error = it.message ?: "It couldn't be sent" }
                        busy = false
                    }
                },
            ) { Text(if (busy) "Sending…" else "Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

private val client = OkHttpClient()

private suspend fun send(access: BridgeAccess, kind: String, text: String, version: String) {
    val body = JSONObject().put("kind", kind).put("text", text).put("app", "android").put("version", version)
    val (code, error) = access.tokens.withAccessToken(access.sessionId) { token ->
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(access.homeserverUrl.trimEnd('/') + "/_synapse/client/telemat/feedback")
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                response.code to runCatching { JSONObject(response.body.string()).optString("error") }.getOrDefault("")
            }
        }
    }
    if (code !in 200..299) error(error.ifEmpty { "The server answered $code" })
}
