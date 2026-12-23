/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.invite

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.libraries.androidutils.clipboard.AndroidClipboardHelper
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

private val USES = listOf(1 to "One person", 5 to "Up to 5", 20 to "Up to 20")

private data class ServerInvite(val code: String, val link: String, val uses: Int, val expiresAt: Long)

/** For the server's admins: a link with which someone can make an account on it. */
@Composable
fun InviteDialog(access: BridgeAccess, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uses by rememberSaveable { mutableIntStateOf(1) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var invite by remember { mutableStateOf<ServerInvite?>(null) }

    invite?.let {
        val who = if (it.uses == 1) "One person" else "Up to ${it.uses} people"
        val until = DateFormat.getDateInstance(DateFormat.LONG).format(Date(it.expiresAt))
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Invite link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("$who can make an account with it, until $until. Send it only to ${if (it.uses == 1) "them" else "those you invite"}.")
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(it.link, color = MaterialTheme.colorScheme.onSurface)
                            Text("Or just the code: ${it.code}")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { context.copy(it.link) }) { Text("Copy") }
                TextButton(onClick = { context.share(it.link) }) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Invite to Telemat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Makes a link for signing up on ${access.sessionId.domainName}, valid for 14 days. How many people is it for?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    USES.forEach { (n, label) ->
                        FilterChip(selected = n == uses, onClick = { uses = n }, label = { Text(label) })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            invite = createInvite(access, uses)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.message ?: "The link couldn't be made"
                        }
                        busy = false
                    }
                },
            ) { Text(if (busy) "Creating…" else "Create link") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

private fun Context.copy(link: String) = AndroidClipboardHelper(this).copyPlainText(link) {
    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
}

private fun Context.share(link: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Join me on Telemat: $link")
    try {
        startActivity(Intent.createChooser(send, null))
    } catch (_: ActivityNotFoundException) {
        copy(link)
    }
}

private val client = OkHttpClient()

/** Whether the user can invite people to the homeserver: its admins can, where it has the module (telemat-server). */
suspend fun canInviteToServer(access: BridgeAccess): Boolean = try {
    request(access, null).first in 200..299
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    false
}

private suspend fun createInvite(access: BridgeAccess, uses: Int): ServerInvite {
    val (code, json) = request(access, JSONObject().put("uses", uses))
    if (code !in 200..299) error(json.optString("error").ifEmpty { "The server answered $code" })
    return ServerInvite(json.getString("code"), json.getString("link"), json.getInt("uses"), json.getLong("expires_at"))
}

private suspend fun request(access: BridgeAccess, body: JSONObject?): Pair<Int, JSONObject> =
    access.tokens.withAccessToken(access.sessionId) { token ->
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(access.homeserverUrl.trimEnd('/') + "/_synapse/client/telemat/invites")
                .header("Authorization", "Bearer $token")
                .apply { if (body != null) post(body.toString().toRequestBody("application/json".toMediaType())) }
                .build()
            client.newCall(request).execute().use { response ->
                response.code to runCatching { JSONObject(response.body.string()) }.getOrDefault(JSONObject())
            }
        }
    }
