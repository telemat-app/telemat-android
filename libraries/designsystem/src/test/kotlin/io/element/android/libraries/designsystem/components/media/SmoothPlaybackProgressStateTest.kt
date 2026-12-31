/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.media

import androidx.compose.runtime.BroadcastFrameClock
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SmoothPlaybackProgressStateTest {
    @Test
    fun `the start of a playback is smooth, with a player that starts late and reports irregularly`() = runTest {
        // Frame time to player position: silent for 230 ms, then samples about every 100 ms, up to 60 ms late.
        val samples = mapOf(
            0L to 0L, 112L to 0L, 240L to 5L, 368L to 90L, 448L to 215L, 576L to 300L, 672L to 440L, 800L to 510L,
            896L to 655L, 1008L to 770L, 1120L to 850L, 1232L to 1000L, 1344L to 1090L, 1456L to 1220L,
        )
        val positions = positionsWhilePlaying(samples, lastFrameMs = 1_600L)
        val steps = positions.zipWithNext { a, b -> b - a }
        // Never back, and never more than twice the normal speed.
        assertThat(steps.min()).isAtLeast(0f)
        assertThat(steps.max()).isLessThan(FRAME_MS * 2f)
        // Once moving, no standstill.
        assertThat(steps.dropWhile { it == 0f }.min()).isGreaterThan(FRAME_MS * 0.4f)
        // Still with the sound at the end.
        assertThat(positions.last()).isWithin(120f).of(1_600f - 235f)
    }

    private fun TestScope.positionsWhilePlaying(samples: Map<Long, Long>, lastFrameMs: Long): List<Float> {
        val clock = BroadcastFrameClock()
        val state = SmoothPlaybackProgressState(0f)
        val job = launch(clock) { state.animate(isPlaying = true, durationMs = DURATION_MS, playbackSpeed = 1f) }
        runCurrent()
        val positions = (0L..lastFrameMs step FRAME_MS).map { frameMs ->
            samples[frameMs]?.let { state.onPlayerProgress(it.toFloat() / DURATION_MS) }
            clock.sendFrame(frameMs * 1_000_000L)
            runCurrent()
            state.progress * DURATION_MS
        }
        job.cancel()
        return positions
    }

    private companion object {
        const val DURATION_MS = 9_000L
        const val FRAME_MS = 16L
    }
}
