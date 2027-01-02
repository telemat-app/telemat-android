/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import android.annotation.SuppressLint
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.api.telemat.NETWORKS
import io.element.android.libraries.matrix.api.telemat.ownBridge
import io.element.android.libraries.ownbridge.OwnBridges
import io.element.android.libraries.qrcode.QrCodeImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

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
                    access = access,
                    network = current.first,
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
                    val offered by produceState<List<Pair<String, String>>?>(null) { value = api.offeredNetworks() }
                    if (offered == null) CircularProgressIndicator(modifier = Modifier.padding(vertical = 16.dp))
                    offered?.forEach { (bridge, name) ->
                        NetworkRow(api, access, bridge, name, refresh, onConnect = { connecting = bridge to name })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkRow(api: BridgeApi, access: BridgeAccess, network: String, name: String, refresh: Int, onConnect: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ownBridges = OwnBridges(LocalContext.current)
    var reload by remember { mutableIntStateOf(0) }
    var disconnecting by remember { mutableStateOf<BridgeLogin?>(null) }
    var isHere by remember { mutableStateOf(false) }
    var disconnectError by remember { mutableStateOf<String?>(null) }
    val logins by produceState<Result<List<BridgeLogin>>?>(null, refresh, reload) {
        value = runCatching {
            isHere = ownBridges.hasCurrent(api.ownBridges(), access, network)
            val onServer = if (api.serverBridges()?.contains(network) != false) api.logins(network) else emptyList()
            onServer + api.ownLogins(network)
        }
        // One left running by a sign-in that wasn't finished.
        runCatching { ownBridges.pauseIfUnused(api, access, network) }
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
                                listOfNotNull(
                                    login.name + login.handle?.let { " ($it)" }.orEmpty(),
                                    login.place(isHere),
                                    accountStateText(login.state),
                                ).joinToString(" · "),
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
                    disconnectError = runCatching {
                        api.logout(login.bridge, login.id)
                        if (login.bridge == ownBridge(network)) ownBridges.pauseIfUnused(api, access, network)
                    }.exceptionOrNull()
                        ?.let { "Couldn't disconnect: ${it.message}" }
                    reload++
                }
            },
            onDismiss = { disconnecting = null },
        )
    }
}

/** Where the account is connected, when it isn't on the server like the others. */
private fun BridgeLogin.place(isHere: Boolean): String? = when {
    !bridge.startsWith("own-") -> null
    isHere -> "on this phone"
    else -> "on another device"
}

/** The messengers that can be connected: those the server has a bridge for, or lets the user have their own for. */
private suspend fun BridgeApi.offeredNetworks(): List<Pair<String, String>> {
    val onServer = runCatching { serverBridges() }.getOrNull() ?: return NETWORKS
    val own = runCatching { ownBridges() }.getOrDefault(OwnBridgeNetworks())
    return NETWORKS.filter { (network, _) -> network in onServer || network in own.possible || network in own.registered }
}

/** The accounts on the user's own bridge: none when they have no such bridge, or when its device is offline. */
private suspend fun BridgeApi.ownLogins(network: String): List<BridgeLogin> =
    if (network in ownBridges().registered) runCatching { logins(ownBridge(network)) }.getOrDefault(emptyList()) else emptyList()

/** Whether the user's bridge to [network], as the server knows it now, is the one on this phone. */
private fun OwnBridges.hasCurrent(own: OwnBridgeNetworks, access: BridgeAccess, network: String): Boolean =
    find(access.sessionId.value, network)?.let { it.tokenId == own.tokenIds[network] } == true

/** Stops this phone's bridge once there's no account on it. */
private suspend fun OwnBridges.pauseIfUnused(api: BridgeApi, access: BridgeAccess, network: String) {
    val bridge = find(access.sessionId.value, network)?.takeIf { !it.isPaused } ?: return
    if (runCatching { api.logins(ownBridge(network)) }.getOrNull()?.isEmpty() == true) pause(bridge)
}

/**
 * Has this phone's bridge to [network] running, and waits until the server reaches it. One the user had on another device
 * goes on here with the same chats, if there's a backup this device can open; else it's a new one.
 */
private suspend fun OwnBridges.start(api: BridgeApi, access: BridgeAccess, network: String, name: String) {
    val own = api.ownBridges()
    val isHere = hasCurrent(own, access, network)
    val isElsewhere = network in own.registered && !isHere
    val key = access.encryption?.deriveKey(OwnBridges.BACKUP_PURPOSE)
    val database = if (isElsewhere && key != null) api.ownBridgeBackup(network)?.let { openBackup(it, key) } else null
    val registration = api.registerOwnBridge(network, isNew = isElsewhere && database == null, isMoving = database != null)
    // What this phone had before the other device took over is older than what comes now.
    if (!isHere) all().filter { it.userId == access.sessionId.value && it.network == network }.forEach(::remove)
    add(network, name, access.homeserverUrl, registration, key, database)
    val deadline = TimeSource.Monotonic.markNow() + 45.seconds
    while (runCatching { api.flows(ownBridge(network)) }.isFailure) {
        check(deadline.hasNotPassedNow()) { "$name couldn't be started on this phone. Check that it's online, and try again." }
        delay(1.seconds)
    }
}

/** Walks through a bridge's login: the way to sign in, then each step the bridge asks for, until it's connected. */
@Composable
private fun LoginView(api: BridgeApi, access: BridgeAccess, network: String, name: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val ownBridges = remember { OwnBridges(context) }
    // On this phone unless it can't, or the user has an account of the messenger on the server already.
    var place by remember { mutableStateOf<ConnectPlace?>(null) }
    val bridge = if (place?.onPhone == true) ownBridge(network) else network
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

    // Most likely the same as on the messengers that are connected already.
    val knownPhone by produceState<String?>(null) {
        value = runCatching { api.bridges().firstNotNullOfOrNull { (bridge, _) -> runCatching { api.logins(bridge) }.getOrNull()?.firstNotNullOfOrNull { it.phone } } }
            .getOrNull()
            ?.let { if (it.startsWith("+")) it else "+$it" }
    }
    LaunchedEffect(network) {
        val own = if (ownBridges.canRun(network)) runCatching { api.ownBridges() }.getOrDefault(OwnBridgeNetworks()) else OwnBridgeNetworks()
        val canBeHere = network in own.possible
        place = ConnectPlace(
            canChoose = canBeHere && runCatching { api.serverBridges() }.getOrNull()?.contains(network) != false,
            onPhone = canBeHere && runCatching { api.logins(network) }.getOrNull().isNullOrEmpty(),
            isOnOtherDevice = network in own.registered && !ownBridges.hasCurrent(own, access, network),
            isBackedUp = network in own.backedUp && access.encryption?.deriveKey(OwnBridges.BACKUP_PURPOSE) != null,
        )
    }
    LaunchedEffect(place) {
        val current = place ?: return@LaunchedEffect
        error = null
        if (current.onPhone) return@LaunchedEffect
        runCatching { api.flows(network) }
            .onSuccess { flows = it }
            .onFailure { error = it.message }
    }
    // A step shown on screen (a QR code, a code to type on the phone) waits on the bridge until the phone acts.
    LaunchedEffect(step) {
        val current = step
        if (current?.type == "display_and_wait") run { api.submit(bridge, current) }
    }
    BackHandler {
        val unfinished = step?.takeIf { it.type != "complete" }
        // Not in this screen's scope, which ends with it.
        CoroutineScope(Dispatchers.Main).launch {
            unfinished?.let { api.cancel(bridge, it) }
            if (place?.onPhone == true) ownBridges.pauseIfUnused(api, access, network)
        }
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
                if (place?.onPhone == true) KeepRunning(name)
                Button(onClick = onDone) { Text("Done") }
            }
            current?.type == "cookies" && current.cookies != null -> {
                // Not the bridge's instructions, which are for copying cookies by hand.
                Text("Sign in to $name. Telemat goes on by itself once you're in.")
                if (busy) CircularProgressIndicator()
                CookieWebView(params = current.cookies, onCookies = { cookies -> run { api.submit(bridge, current, cookies) } })
            }
            current?.type == "display_and_wait" && current.display?.optString("type") == "code" -> CodeForApp(current, network, name)
            current?.type == "display_and_wait" -> DisplayStep(current)
            current != null -> InputStep(current, busy, network, knownPhone, onSubmit = { fields -> run { api.submit(bridge, current, fields) } })
            place == null || place?.onPhone == false && flows == null -> CircularProgressIndicator()
            else -> {
                val onPhone = place?.onPhone == true
                val ways = remember(flows, onPhone) { if (onPhone) connectWaysOnPhone(network) else connectWays(network, flows.orEmpty()) }
                var showOther by remember { mutableStateOf(false) }
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ConnectFacts(api, network, name, place)
                    (ways.main + if (showOther) ways.other else emptyList()).forEach { way ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !busy) {
                                run {
                                    if (onPhone) ownBridges.start(api, access, network, name)
                                    api.start(bridge, way.id)
                                }
                            },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(way.title, fontWeight = FontWeight.SemiBold)
                                if (way.detail.isNotEmpty()) {
                                    Text(way.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (busy) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    if (ways.other.isNotEmpty() && !showOther) {
                        TextButton(onClick = { showOther = true }) { Text("Other ways") }
                    }
                    place?.takeIf { it.canChoose }?.let { current ->
                        TextButton(onClick = { place = current.copy(onPhone = !current.onPhone) }, enabled = !busy) {
                            Text(if (current.onPhone) "Connect it on the server instead, without this phone" else "Connect it on this phone instead")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Where a messenger gets connected.
 *
 * @param canChoose whether this phone can do it, else it's the server.
 * @param isOnOtherDevice whether another device of the user's does it already, or did.
 * @param isBackedUp whether this phone can go on with the chats from there.
 */
private data class ConnectPlace(val canChoose: Boolean, val onPhone: Boolean, val isOnOtherDevice: Boolean, val isBackedUp: Boolean)

/** Asks for the phone to let Telemat go on in the background, when it doesn't yet: else messages come late. */
@SuppressLint("BatteryLife")
@Composable
private fun KeepRunning(name: String) {
    val context = LocalContext.current
    fun isAllowed() = context.getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(context.packageName) != false
    var allowed by remember { mutableStateOf(isAllowed()) }
    LifecycleResumeEffect(Unit) {
        allowed = isAllowed()
        onPauseOrDispose { }
    }
    if (allowed) return
    Text("So that $name's messages reach your other devices at once, let Telemat go on in the background.")
    OutlinedButton(
        onClick = {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri())
            runCatching { context.startActivity(intent) }
        },
    ) { Text("Let it go on in the background") }
}

/** What connecting means for the user's chats, before they do it. */
@Composable
private fun ConnectFacts(api: BridgeApi, network: String, name: String, place: ConnectPlace?) {
    val server by produceState(ServerInfo()) {
        runCatching { api.serverInfo() }.onSuccess { value = it }
    }
    val uriHandler = LocalUriHandler.current
    val onPhone = place?.onPhone == true
    val icons = if (onPhone) {
        listOf(CompoundIcons.Mobile(), CompoundIcons.Lock(), CompoundIcons.Link(), CompoundIcons.Devices())
    } else {
        listOf(CompoundIcons.Chat(), CompoundIcons.VisibilityOn(), CompoundIcons.Link())
    }
    val facts = if (onPhone) connectFactsOnPhone(name, server.owner, place.isOnOtherDevice, place.isBackedUp) else connectFacts(network, name, server.owner)
    facts.forEachIndexed { index, fact ->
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

/** A code the messenger's own app asks for, which is on this phone most likely: it's copied, and the app opened. */
@Composable
private fun CodeForApp(step: BridgeLoginStep, network: String, name: String) {
    val context = LocalContext.current
    val code = step.display?.optString("data").orEmpty()
    val app = remember { SamePhone.appOf(context, network) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Text(code, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp, modifier = Modifier.padding(vertical = 8.dp))
        if (network == "whatsapp") {
            Text("WhatsApp now shows a notification about linking a device. Tap it, and paste or type this code.")
            Text(
                "No notification? In WhatsApp, open ⋮ → Linked devices → Link a device → Link with phone number instead.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (step.instructions.isNotEmpty()) {
            Text(step.instructions)
        }
        Button(
            onClick = {
                SamePhone.copyCode(context, code)
                app?.let { runCatching { context.startActivity(it) } }
            },
        ) { Text(if (app != null) "Copy the code and open $name" else "Copy the code") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text("Telemat goes on by itself once you're done there", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Opens Telegram for its code, and takes the one copied there on the way back. */
@Composable
private fun CodeFromTelegram(onCode: (String) -> Unit) {
    val context = LocalContext.current
    val app = remember { SamePhone.appOf(context, "telegram") } ?: return
    var wentThere by remember { mutableStateOf(false) }
    val window = LocalWindowInfo.current
    // The clipboard can only be read once the app has the screen again.
    LaunchedEffect(window.isWindowFocused) {
        if (!wentThere || !window.isWindowFocused) return@LaunchedEffect
        wentThere = false
        SamePhone.copiedTelegramCode(context)?.let(onCode)
    }
    Text("Copy the code from the chat “Telegram” in your Telegram app. It's filled in here when you come back.")
    OutlinedButton(
        onClick = {
            wentThere = true
            runCatching { context.startActivity(app) }
        },
    ) { Text("Open Telegram") }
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
private fun InputStep(
    step: BridgeLoginStep,
    busy: Boolean,
    network: String,
    knownPhone: String?,
    onSubmit: (Map<String, String>) -> Unit,
) {
    val values = remember(step.stepId) {
        mutableStateMapOf<String, String>().apply {
            step.inputFields.forEach { field ->
                val known = knownPhone.takeIf { field.optString("type") == "phone_number" }
                put(field.optString("id"), field.optString("default_value").ifEmpty { known.orEmpty() })
            }
        }
    }
    val telegramCode = step.inputFields.singleOrNull()?.takeIf { network == "telegram" && "login.code" in step.stepId }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (step.instructions.isNotEmpty()) Text(step.instructions)
        telegramCode?.let { field ->
            CodeFromTelegram(onCode = { code ->
                values[field.optString("id")] = code
                onSubmit(values.toMap())
            })
        }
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
                // What the phone knows, offered above the keyboard.
                modifier = Modifier.fillMaxWidth().semantics {
                    when (type) {
                        "phone_number" -> contentType = ContentType.PhoneNumber
                        "2fa_code" -> contentType = ContentType.SmsOtpCode
                        "password" -> contentType = ContentType.Password
                        "username" -> contentType = ContentType.Username
                    }
                },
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
