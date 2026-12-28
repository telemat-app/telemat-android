/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.verifysession.impl.handshake

import com.google.common.truth.Truth.assertThat
import io.element.android.features.verifysession.api.VerificationHandshake
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.FlowId
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val A_FLOW_ID = FlowId("flow1")
private val ANOTHER_FLOW_ID = FlowId("flow2")

// Robolectric for JSONObject
@RunWith(RobolectricTestRunner::class)
class DefaultVerificationHandshakeTest {
    private val received = MutableSharedFlow<String>(extraBufferCapacity = 10)
    private val sent = mutableListOf<Pair<String, String>>()
    private val foregroundStateService = FakeAppForegroundStateService()

    private class Client(
        client: FakeMatrixClient,
        private val received: Flow<String>,
        private val sent: MutableList<Pair<String, String>>,
    ) : MatrixClient by client {
        override fun ownDeviceMessagesFlow(eventType: String) = received
        override suspend fun sendToOwnDevices(eventType: String, content: String): Result<Unit> {
            val json = JSONObject(content)
            sent.add(json.getString("action") to json.getString("transaction_id"))
            return Result.success(Unit)
        }
    }

    private fun TestScope.createHandshake(service: FakeSessionVerificationService = FakeSessionVerificationService()) = DefaultVerificationHandshake(
        client = Client(FakeMatrixClient(sessionCoroutineScope = backgroundScope), received, sent),
        sessionVerificationService = service,
        appForegroundStateService = foregroundStateService,
        sessionCoroutineScope = backgroundScope,
    )

    private fun receive(action: String, flowId: FlowId) = received.tryEmit(
        JSONObject().put("action", action).put("transaction_id", flowId.value).put("device_id", "OTHER").put("device_name", "Pixel").toString()
    )

    @Test
    fun `a check is answered at once when the request is displayed`() = runTest {
        val handshake = createHandshake()
        handshake.start()
        handshake.onShown(A_FLOW_ID)
        advanceTimeBy(1.seconds)
        sent.clear()
        receive("check", A_FLOW_ID)
        advanceTimeBy(1.seconds)
        assertThat(sent).containsExactly("shown" to "flow1")
    }

    @Test
    fun `a request which isn't displayed is missing, but only once the app is open`() = runTest {
        foregroundStateService.givenIsInForeground(false)
        createHandshake().start()
        runCurrent()
        receive("check", A_FLOW_ID)
        advanceTimeBy(5.minutes)
        assertThat(sent).isEmpty()
        foregroundStateService.givenIsInForeground(true)
        advanceTimeBy(4.seconds)
        assertThat(sent).isEmpty()
        advanceTimeBy(2.seconds)
        assertThat(sent).containsExactly("missing" to "flow1")
    }

    @Test
    fun `a missing request is sent again, a limited number of times`() = runTest {
        var resends = 0
        lateinit var service: FakeSessionVerificationService
        service = FakeSessionVerificationService(
            resendDeviceVerificationLambda = {
                resends++
                service.deviceVerificationFlowId.value = FlowId("resent$resends")
            },
        )
        val statuses = mutableListOf<VerificationHandshake.Status>()
        val handshake = createHandshake(service)
        backgroundScope.launch { handshake.outgoingStatus().collect { statuses.add(it) } }
        service.deviceVerificationFlowId.value = A_FLOW_ID
        advanceTimeBy(1.seconds)
        assertThat(sent).containsExactly("check" to "flow1")
        receive("missing", A_FLOW_ID)
        advanceTimeBy(1.seconds)
        assertThat(resends).isEqualTo(1)
        // An answer about the previous request doesn't count anymore
        receive("missing", A_FLOW_ID)
        advanceTimeBy(1.seconds)
        assertThat(resends).isEqualTo(1)
        for (i in 1..5) {
            receive("missing", service.deviceVerificationFlowId.value!!)
            advanceTimeBy(1.seconds)
        }
        assertThat(resends).isEqualTo(3)
        advanceTimeBy(20.seconds)
        assertThat(statuses.last()).isEqualTo(VerificationHandshake.Status(shownOn = emptyList(), noAnswer = true))
        receive("shown", service.deviceVerificationFlowId.value!!)
        advanceTimeBy(1.seconds)
        assertThat(statuses.last()).isEqualTo(VerificationHandshake.Status(shownOn = listOf("Pixel"), noAnswer = false))
    }

    @Test
    fun `the devices aren't asked anymore once the request is displayed, nor is it sent again`() = runTest {
        val service = FakeSessionVerificationService()
        val handshake = createHandshake(service)
        backgroundScope.launch { handshake.outgoingStatus().collect { } }
        service.deviceVerificationFlowId.value = ANOTHER_FLOW_ID
        advanceTimeBy(1.seconds)
        receive("shown", ANOTHER_FLOW_ID)
        receive("missing", ANOTHER_FLOW_ID)
        advanceTimeBy(9.minutes)
        assertThat(sent).containsExactly("check" to "flow2")
    }
}
