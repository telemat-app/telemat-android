/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.matrix.api.telemat.NETWORKS
import io.element.android.libraries.qrcode.QrCodeImage
import kotlinx.coroutines.launch

/**
 * Telemat's Accounts: the messengers connected to the user's Matrix account through the bridges, connected and
 * disconnected here instead of in a chat with each bridge's bot. Messenger and Instagram sign in in a browser inside
 * the app, which hands the bridge the cookies of the login.
 */
@Composable
fun AccountsDialog(access: BridgeAccess, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            AccountsScreen(access = access, onClose = onDismiss)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountsScreen(access: BridgeAccess, onClose: () -> Unit) {
    val api = remember(access) { BridgeApi(access) }
    var connecting by remember { mutableStateOf<Pair<String, String>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(connecting?.let { "Connect ${it.second}" } ?: "Messengers") },
                navigationIcon = {
                    IconButton(onClick = { if (connecting != null) connecting = null else onClose() }) {
                        Icon(CompoundIcons.ArrowLeft(), contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            val current = connecting
            if (current != null) {
                LoginView(
                    api = api,
                    bridge = current.first,
                    name = current.second,
                    onDone = {
                        connecting = null
                        refresh++
                    },
                )
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(
                        "Your chats on other messengers, here with the others. Each messenger's own app keeps working.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    NETWORKS.forEach { (bridge, name) ->
                        NetworkRow(api, bridge, name, refresh, onConnect = { connecting = bridge to name })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkRow(api: BridgeApi, bridge: String, name: String, refresh: Int, onConnect: () -> Unit) {
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }
    var disconnecting by remember { mutableStateOf<BridgeLogin?>(null) }
    var disconnectError by remember { mutableStateOf<String?>(null) }
    val logins by produceState<Result<List<BridgeLogin>>?>(null, refresh, reload) {
        value = runCatching { api.logins(bridge) }
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onConnect) {
                Text(if (logins?.getOrNull().isNullOrEmpty()) "Connect" else "Connect another")
            }
        }
        when (val result = logins) {
            null -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            else -> result.fold(
                onSuccess = { list ->
                    list.forEach { login ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${login.name}${login.handle?.let { " ($it)" }.orEmpty()} · ${accountStateText(login.state)}",
                                color = if (login.needsAttention) MaterialTheme.colorScheme.error else Color.Unspecified,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { disconnecting = login }) { Text("Disconnect", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                },
                onFailure = { Text(it.message.orEmpty(), color = MaterialTheme.colorScheme.error) },
            )
        }
        disconnectError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    disconnecting?.let { login ->
        ConfirmationDialog(
            title = "Disconnect ${login.name}?",
            content = "New $name messages won't come to Telemat any more. The chats you have here stay, and nothing changes in $name.",
            submitText = "Disconnect",
            destructiveSubmit = true,
            onSubmitClick = {
                disconnecting = null
                scope.launch {
                    disconnectError = runCatching { api.logout(bridge, login.id) }.exceptionOrNull()
                        ?.let { "Couldn't disconnect: ${it.message}" }
                    reload++
                }
            },
            onDismiss = { disconnecting = null },
        )
    }
}


/** Walks through a bridge's login: the way to sign in, then each step the bridge asks for, until it's connected. */
@Composable
private fun LoginView(api: BridgeApi, bridge: String, name: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var flows by remember { mutableStateOf<List<BridgeLoginFlow>?>(null) }
    var step by remember { mutableStateOf<BridgeLoginStep?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun run(block: suspend () -> BridgeLoginStep) {
        scope.launch {
            busy = true
            error = null
            runCatching { block() }
                .onSuccess { step = it }
                .onFailure { error = it.message }
            busy = false
        }
    }

    LaunchedEffect(bridge) {
        runCatching { api.flows(bridge) }
            .onSuccess { flows = it }
            .onFailure { error = it.message }
    }
    // A step shown on screen (a QR code, a code to type on the phone) waits on the bridge until the phone acts.
    LaunchedEffect(step) {
        val current = step
        if (current?.type == "display_and_wait") run { api.submit(bridge, current) }
    }
    BackHandler {
        step?.takeIf { it.type != "complete" }?.let { scope.launch { api.cancel(bridge, it) } }
        onDone()
    }

    val current = step
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when {
            current?.type == "complete" -> {
                Text("$name is connected. Your chats are coming in, the newest first. You can close this meanwhile.")
                Button(onClick = onDone) { Text("Done") }
            }
            current?.type == "cookies" && current.cookies != null -> {
                Text(current.instructions.ifEmpty { "Sign in to $name. Telemat continues by itself once you're in." })
                if (busy) CircularProgressIndicator()
                CookieWebView(params = current.cookies, onCookies = { cookies -> run { api.submit(bridge, current, cookies) } })
            }
            current?.type == "display_and_wait" -> DisplayStep(current)
            current != null -> InputStep(current, busy, onSubmit = { fields -> run { api.submit(bridge, current, fields) } })
            flows == null -> CircularProgressIndicator()
            else -> {
                val ways = remember(flows) { connectWays(bridge, flows.orEmpty()) }
                var showOther by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ConnectFacts(api, bridge, name)
                    (ways.main + if (showOther) ways.other else emptyList()).forEach { way ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) { run { api.start(bridge, way.id) } },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(way.title, fontWeight = FontWeight.SemiBold)
                                if (way.detail.isNotEmpty()) {
                                    Text(way.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (ways.other.isNotEmpty() && !showOther) {
                        TextButton(onClick = { showOther = true }) { Text("Other ways") }
                    }
                }
            }
        }
    }
}

/** What connecting means for the user's chats, before they do it. */
@Composable
private fun ConnectFacts(api: BridgeApi, bridge: String, name: String) {
    val server by produceState(ServerInfo()) {
        runCatching { api.serverInfo() }.onSuccess { value = it }
    }
    val uriHandler = LocalUriHandler.current
    val icons = listOf(CompoundIcons.Chat(), CompoundIcons.VisibilityOn(), CompoundIcons.Link())
    connectFacts(bridge, name, server.owner).forEachIndexed { index, fact ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icons[index], contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp).size(20.dp))
            Column {
                Text(fact.title, fontWeight = FontWeight.SemiBold)
                Text(fact.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
    server.privacyUrl?.let { url ->
        TextButton(onClick = { runCatching { uriHandler.openUri(url) } }) { Text("More about your data") }
    }
}

@Composable
private fun DisplayStep(step: BridgeLoginStep) {
    val display = step.display
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (step.instructions.isNotEmpty()) Text(step.instructions)
        val data = display?.optString("data").orEmpty()
        when (display?.optString("type")) {
            "qr" -> if (data.isNotEmpty()) QrCodeImage(data = data, modifier = Modifier.padding(16.dp).size(260.dp))
            "code", "emoji" -> Text(data, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, modifier = Modifier.padding(16.dp))
        }
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun InputStep(step: BridgeLoginStep, busy: Boolean, onSubmit: (Map<String, String>) -> Unit) {
    val values = remember(step.stepId) {
        mutableStateMapOf<String, String>().apply {
            step.inputFields.forEach { put(it.optString("id"), it.optString("default_value")) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (step.instructions.isNotEmpty()) Text(step.instructions)
        step.inputFields.forEach { field ->
            val id = field.optString("id")
            val type = field.optString("type")
            val options = field.selectOptions()
            if (type == "select" && options.isNotEmpty()) {
                // A choice, like which Instagram profile to connect: tapping one picks it, and goes on when it's the
                // only question of the step.
                Text(field.opt("name").asText(), fontWeight = FontWeight.SemiBold)
                options.forEach { (value, label) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = if (values[id] == value) 6.dp else 1.dp,
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                            values[id] = value
                            if (step.inputFields.size == 1) onSubmit(values.toMap())
                        },
                    ) {
                        Text(label, modifier = Modifier.padding(16.dp))
                    }
                }
                return@forEach
            }
            OutlinedTextField(
                value = values[id].orEmpty(),
                onValueChange = { values[id] = it },
                label = { Text(field.opt("name").asText()) },
                supportingText = field.opt("description").asText().takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                singleLine = true,
                visualTransformation = if (type == "password") PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when (type) {
                        "password" -> KeyboardType.Password
                        "email" -> KeyboardType.Email
                        "phone_number" -> KeyboardType.Phone
                        "2fa_code" -> KeyboardType.Number
                        else -> KeyboardType.Text
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(onClick = { onSubmit(values.toMap()) }, enabled = !busy) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Continue")
        }
    }
}

/** The options of a select field, as (value, label): each an object with both, or a bare string. */
private fun org.json.JSONObject.selectOptions(): List<Pair<String, String>> {
    val array = optJSONArray("options") ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        when (val option = array.opt(i)) {
            is String -> option to option
            is org.json.JSONObject -> option.optString("value").let { value -> value to option.opt("label").asText().ifEmpty { value } }
            else -> null
        }
    }
}
