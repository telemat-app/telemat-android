/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl.handshake

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.verifysession.api.VerificationHandshake
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.FlowId
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import io.element.android.services.appnavstate.api.AppForegroundStateService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds

/**
 * Shared with Telemat for the web (telemat/verificationHandshake.ts):
 * `{"action": "check" | "shown" | "missing", "transaction_id": ..., "device_id": ..., "device_name": ...}`, with the device which sends it.
 */
private const val HANDSHAKE_TYPE = "org.interferolog.verification"
private const val ACTION_CHECK = "check"
private const val ACTION_SHOWN = "shown"
private const val ACTION_MISSING = "missing"

// When the other devices are asked, after the request was sent. More than once, for an app which is restarted in between.
private val CHECK_DELAYS = listOf(0, 15, 20, 40, 75, 150).map { it.seconds }

// How long an open app has to display a request, before it says that it doesn't have it.
private val DISPLAY_DELAY = 5.seconds

// After how long without an answer the user is told.
private val NO_ANSWER_DELAY = 20.seconds

private const val MAX_RESENDS = 3

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultVerificationHandshake(
    private val client: MatrixClient,
    private val sessionVerificationService: SessionVerificationService,
    private val appForegroundStateService: AppForegroundStateService,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : VerificationHandshake {
    private data class Answer(val flowId: FlowId, val isShown: Boolean, val deviceName: String)

    private val started = AtomicBoolean(false)
    private val shown = ConcurrentHashMap.newKeySet<FlowId>()
    private val checks = ConcurrentHashMap<String, Job>()

    // An answer can come before the flow of the request is known
    private val answers = MutableSharedFlow<Answer>(replay = 16, extraBufferCapacity = 16)

    override fun start() {
        if (!started.compareAndSet(false, true)) return
        sessionCoroutineScope.launch {
            client.ownDeviceMessagesFlow(HANDSHAKE_TYPE).collect { json ->
                runCatching { receive(JSONObject(json)) }.onFailure { Timber.w(it, "Couldn't take in a verification check") }
            }
        }
    }

    private suspend fun receive(json: JSONObject) {
        val flowId = FlowId(json.getString("transaction_id"))
        val deviceId = json.getString("device_id")
        if (deviceId == client.deviceId.value) return
        when (val action = json.getString("action")) {
            ACTION_CHECK -> {
                // Only the last request of a device counts
                checks.remove(deviceId)?.cancel()
                checks[deviceId] = sessionCoroutineScope.launch { answerCheck(flowId) }
            }
            ACTION_SHOWN, ACTION_MISSING -> {
                Timber.i("Verification request $flowId is $action on $deviceId")
                answers.emit(Answer(flowId, action == ACTION_SHOWN, json.optString("device_name").ifBlank { deviceId }))
            }
        }
    }

    private suspend fun answerCheck(flowId: FlowId) {
        if (flowId !in shown) {
            // Not missing yet when the app is closed: it's displayed once the app is opened
            appForegroundStateService.isInForeground.first { it }
            delay(DISPLAY_DELAY)
        }
        if (flowId in shown) {
            send(ACTION_SHOWN, flowId)
        } else {
            Timber.w("Verification request $flowId isn't displayed, asking for a new one")
            send(ACTION_MISSING, flowId)
        }
    }

    override fun onShown(flowId: FlowId) {
        if (!shown.add(flowId)) return
        Timber.i("Verification request $flowId is displayed")
        sessionCoroutineScope.launch { send(ACTION_SHOWN, flowId) }
    }

    override fun outgoingStatus(): Flow<VerificationHandshake.Status> = channelFlow {
        start()
        var resends = 0
        sessionVerificationService.deviceVerificationFlowId.filterNotNull().collectLatest { flowId ->
            send(VerificationHandshake.Status(shownOn = emptyList(), noAnswer = false))
            coroutineScope {
                val waiting = launch {
                    launch {
                        delay(NO_ANSWER_DELAY)
                        this@channelFlow.send(VerificationHandshake.Status(shownOn = emptyList(), noAnswer = true))
                    }
                    CHECK_DELAYS.forEach {
                        delay(it)
                        send(ACTION_CHECK, flowId)
                    }
                }
                val shownOn = mutableSetOf<String>()
                answers.filter { it.flowId == flowId }.collect { answer ->
                    if (answer.isShown) {
                        waiting.cancel()
                        shownOn.add(answer.deviceName)
                        this@channelFlow.send(VerificationHandshake.Status(shownOn = shownOn.toList(), noAnswer = false))
                    } else if (shownOn.isEmpty() && resends < MAX_RESENDS) {
                        resends++
                        Timber.w("Verification request $flowId is missing on ${answer.deviceName}, sending a new one ($resends/$MAX_RESENDS)")
                        // The new request has a new flow, with which this starts again
                        sessionVerificationService.resendDeviceVerification()
                    }
                }
            }
        }
    }

    private suspend fun send(action: String, flowId: FlowId) {
        val content = JSONObject()
            .put("action", action)
            .put("transaction_id", flowId.value)
            .put("device_id", client.deviceId.value)
        if (action == ACTION_SHOWN || action == ACTION_MISSING) {
            content.put("device_name", sessionVerificationService.ownDeviceName())
        }
        client.sendToOwnDevices(HANDSHAKE_TYPE, content.toString())
            .onFailure { Timber.w(it, "Couldn't send a verification $action") }
    }
}
