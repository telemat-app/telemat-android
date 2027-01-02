/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event.autoplay

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemVideoContent
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.delay
import kotlin.time.Duration

/** The diameter of a video message in the timeline, close to Telegram's. */
private val ROUND_VIDEO_SIZE = 220.dp

/** Its diameter while it plays with sound, if the bubble has room for it. */
private val ROUND_VIDEO_EXPANDED_SIZE = 360.dp
private const val EXPANDED_HEIGHT_SHARE = 0.6f
private const val EXPAND_DURATION_MS = 250

/** The video message which plays with sound: one at a time, in the whole app. */
private val playingWithSound = mutableStateOf<Any?>(null)

/**
 * A Telegram video message ("circle"): it plays muted in a loop, and a tap plays it from the start with sound,
 * larger and with the progress drawn around the circle. Then a tap pauses it, and dragging along the ring goes through it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineItemRoundVideoView(
    content: TimelineItemVideoContent,
    state: AutoplayVideoState,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val self = remember { Any() }
    val withSound = playingWithSound.value === self
    fun stop() {
        if (playingWithSound.value === self) playingWithSound.value = null
    }
    DisposableEffect(Unit) {
        onDispose { stop() }
    }
    val expandedSize = min(ROUND_VIDEO_EXPANDED_SIZE, LocalConfiguration.current.screenHeightDp.dp * EXPANDED_HEIGHT_SHARE)
    val size by animateDpAsState(
        targetValue = if (withSound) max(ROUND_VIDEO_SIZE, expandedSize) else ROUND_VIDEO_SIZE,
        animationSpec = tween(EXPAND_DURATION_MS),
        label = "roundVideoSize",
    )
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    LaunchedEffect(withSound) {
        if (withSound) {
            // Once it has grown: at the edge of the screen it would be cut off.
            delay(EXPAND_DURATION_MS.toLong())
            bringIntoViewRequester.bringIntoView()
        }
    }
    var progress by remember { mutableFloatStateOf(0f) }
    var isPaused by remember(withSound) { mutableStateOf(false) }
    // Where the finger on the ring is.
    var dragged by remember(withSound) { mutableStateOf<Float?>(null) }
    BackHandler(enabled = withSound) { stop() }
    Box(
        modifier = modifier
            .bringIntoViewRequester(bringIntoViewRequester)
            // The bubble may be narrower than that: it stays a circle.
            .width(size)
            .aspectRatio(1f)
            .clip(CircleShape)
            .pointerInput(withSound) {
                if (!withSound) return@pointerInput
                awaitEachGesture {
                    // Before the tap, the swipe to reply and the scrolling get it.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val circle = this@pointerInput.size.width.toFloat()
                    if (!isOnRing(down.position.x, down.position.y, circle)) return@awaitEachGesture
                    down.consume()
                    dragged = ringProgress(down.position.x, down.position.y, circle, progress)
                    do {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                        change.consume()
                        progress = ringProgress(change.position.x, change.position.y, circle, progress)
                        dragged = progress
                    } while (change.pressed)
                    dragged = null
                }
            }
            .combinedClickable(
                onClick = {
                    if (withSound) {
                        isPaused = !isPaused
                    } else {
                        playingWithSound.value = self
                        progress = 0f
                    }
                },
                onLongClick = onLongClick,
            ),
    ) {
        AsyncImage(
            model = MediaRequestData(content.thumbnailSource, MediaRequestData.Kind.Content),
            contentDescription = stringResource(CommonStrings.common_video),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .background(ElementTheme.colors.bgSubtleSecondary),
        )
        state.localPath?.let { path ->
            AutoplayVideoPlayer(
                path = path,
                withSound = withSound,
                isPaused = isPaused || dragged != null,
                seekTo = dragged,
                onEnded = { if (dragged == null) stop() },
                onProgress = { if (dragged == null) progress = it },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (withSound) {
            val ringColor = Color.White
            val isDragging = dragged != null
            Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                drawCircle(color = ringColor.copy(alpha = 0.3f), style = Stroke(width = 3.dp.toPx()))
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(width = (if (isDragging) 5 else 3).dp.toPx(), cap = StrokeCap.Round),
                )
                // To take hold of.
                rotate(360f * progress) {
                    drawCircle(color = ringColor, radius = (if (isDragging) 7 else 5).dp.toPx(), center = Offset(this.size.width / 2, 0f))
                }
            }
        }
        if (isPaused && dragged == null) {
            Icon(
                imageVector = CompoundIcons.PlaySolid(),
                contentDescription = stringResource(CommonStrings.a11y_play),
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(14.dp)
                    .size(28.dp),
            )
        }
        DurationChip(
            duration = if (withSound) content.duration * (1.0 - progress) else content.duration,
            withSound = withSound,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun DurationChip(
    duration: Duration,
    withSound: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = duration.toComponents { minutes, seconds, _ -> "%d:%02d".format(minutes, seconds) },
            style = ElementTheme.typography.fontBodyXsMedium,
            color = Color.White,
        )
        if (!withSound) {
            Icon(
                imageVector = CompoundIcons.VolumeOffSolid(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(12.dp),
            )
        }
    }
}
