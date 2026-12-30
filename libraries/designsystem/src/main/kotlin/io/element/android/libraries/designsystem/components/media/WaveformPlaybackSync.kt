/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.components.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.exp

/**
 * Remembers a [SmoothPlaybackProgressState], fed with the player progress samples.
 *
 * @param playbackProgress Latest player progress, from 0 to 1.
 * @param isPlaying Whether media is currently playing. Progress is only extrapolated while this is true.
 * @param durationMs Total media duration in milliseconds. Must be `> 0` to extrapolate.
 * @param playbackSpeed Current playback rate (`1` = realtime).
 */
@Composable
internal fun rememberSmoothPlaybackProgressState(
    playbackProgress: Float,
    isPlaying: Boolean,
    durationMs: Long,
    playbackSpeed: Float,
): SmoothPlaybackProgressState {
    val state = remember { SmoothPlaybackProgressState(playbackProgress) }
    // Applied before the next draw, so a new sample is never shown late.
    SideEffect { state.onPlayerProgress(playbackProgress) }
    LaunchedEffect(state, isPlaying, durationMs, playbackSpeed) {
        state.animate(isPlaying = isPlaying, durationMs = durationMs, playbackSpeed = playbackSpeed)
    }
    return state
}

// How far the player may be from the displayed progress, while playing, before the progress jumps to it.
private const val JUMP_THRESHOLD_MS = 700f

// While paused, a player sample this close to the displayed progress doesn't move it.
private const val PAUSED_TOLERANCE_MS = 250f

// How far the player is assumed to have continued without reporting its position: past that, it is probably loading.
private const val MAX_EXTRAPOLATION_MS = 1_500L

// How quickly a small difference with the player is made up for.
private const val CATCH_UP_MS = 250f

/**
 * Playback progress that moves smoothly while playing.
 *
 * Player samples are relatively infrequent, and a little late, so on every frame the progress moves by the time elapsed since the
 * previous one, slightly faster or slower to meet the position extrapolated from the latest sample. It therefore neither jumps nor
 * goes back while playing, except for a seek, which is shown immediately without waiting for the player to report it.
 *
 * The player says it is playing a moment before any sound comes out: the progress waits for its position to move, instead of
 * running ahead and having to come back.
 *
 * If the system disables animations, the progress only follows the player samples and seeks, and the extrapolation restarts when
 * they are enabled again. Other animator duration scales are ignored, since the cursor tracks the audio.
 */
@Stable
internal class SmoothPlaybackProgressState(initialProgress: Float) {
    /** The progress to display, from 0 to 1. */
    var progress by mutableFloatStateOf(initialProgress)
        private set

    private var lastPlayerProgress = initialProgress

    // Latest player sample or seek, and its frame time, or null to use the one of the next frame.
    private var anchorProgress = initialProgress
    private var anchorTimeMs: Long? = null

    private var previousFrameTimeMs: Long? = null

    // Whether the player position has moved since the playback started.
    private var isPlayerMoving = false

    private var durationMs = 0L
    private var isExtrapolating = false

    /** Takes a new player sample into account. A sample equal to the previous one is ignored, so it does not undo a seek. */
    fun onPlayerProgress(playbackProgress: Float) {
        if (playbackProgress == lastPlayerProgress) return
        val isForward = playbackProgress > lastPlayerProgress
        lastPlayerProgress = playbackProgress
        anchorProgress = playbackProgress
        anchorTimeMs = null
        val distanceMs = abs(playbackProgress - progress) * durationMs
        if (isExtrapolating) {
            if (isForward) isPlayerMoving = true
            if (distanceMs < JUMP_THRESHOLD_MS) return
        } else if (durationMs > 0 && distanceMs < PAUSED_TOLERANCE_MS) {
            return
        }
        progress = playbackProgress
    }

    /** Continues from a user seek, until the player reports its new position. */
    fun seekTo(seekProgress: Float) {
        anchorProgress = seekProgress
        anchorTimeMs = null
        progress = seekProgress
    }

    /** Moves [progress] on every frame while [isPlaying] and animations are enabled. */
    suspend fun animate(isPlaying: Boolean, durationMs: Long, playbackSpeed: Float) {
        this.durationMs = durationMs
        if (!isPlaying) isPlayerMoving = false
        if (!isPlaying || durationMs <= 0L) return
        val motionDurationScale = currentCoroutineContext()[MotionDurationScale]
        snapshotFlow { motionDurationScale?.scaleFactor != 0f }.collectLatest { animationsEnabled ->
            if (animationsEnabled) {
                moveOnEachFrame(durationMs = durationMs, playbackSpeed = playbackSpeed)
            } else {
                // Display the latest player sample or seek.
                progress = anchorProgress
            }
        }
    }

    private suspend fun moveOnEachFrame(durationMs: Long, playbackSpeed: Float): Nothing {
        // The time spent paused, or at a previous speed, doesn't count.
        anchorTimeMs = null
        previousFrameTimeMs = null
        isExtrapolating = true
        try {
            while (true) {
                withFrameMillis { frameTimeMs -> onFrame(frameTimeMs, durationMs, playbackSpeed) }
            }
        } finally {
            isExtrapolating = false
        }
    }

    private fun onFrame(frameTimeMs: Long, durationMs: Long, playbackSpeed: Float) {
        val frameMs = frameTimeMs - (previousFrameTimeMs ?: frameTimeMs)
        previousFrameTimeMs = frameTimeMs
        val sampleAgeMs = frameTimeMs - (anchorTimeMs ?: frameTimeMs.also { anchorTimeMs = it })
        if (!isPlayerMoving) return
        val playerProgress = extrapolatePlaybackProgress(
            progress = anchorProgress,
            elapsedMs = sampleAgeMs.coerceAtMost(MAX_EXTRAPOLATION_MS),
            durationMs = durationMs,
            playbackSpeed = playbackSpeed,
        )
        val next = extrapolatePlaybackProgress(progress = progress, elapsedMs = frameMs, durationMs = durationMs, playbackSpeed = playbackSpeed)
        val catchUp = (playerProgress - next) * (1f - exp(-frameMs / CATCH_UP_MS))
        progress = (next + catchUp).coerceIn(progress.coerceAtMost(1f), 1f)
    }
}

/**
 * Estimated playback progress [elapsedMs] after the player reported [progress], assuming playback continued at [playbackSpeed].
 *
 * @param progress Latest player progress, from 0 to 1.
 * @param elapsedMs Wall-clock milliseconds since [progress] was received.
 * @param durationMs Total media duration in milliseconds. If `<= 0`, [progress] is returned unchanged.
 * @param playbackSpeed Current playback rate (`1` = realtime).
 * @return The estimated progress, never past `1`.
 */
internal fun extrapolatePlaybackProgress(
    progress: Float,
    elapsedMs: Long,
    durationMs: Long,
    playbackSpeed: Float,
): Float {
    if (durationMs <= 0L || !playbackSpeed.isFinite()) return progress
    val elapsedProgress = elapsedMs.coerceAtLeast(0L) * playbackSpeed.coerceAtLeast(0f) / durationMs
    return (progress + elapsedProgress).coerceAtMost(1f)
}
