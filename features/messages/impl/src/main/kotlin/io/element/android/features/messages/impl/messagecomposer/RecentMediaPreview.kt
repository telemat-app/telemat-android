/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.ui.strings.CommonStrings

private const val MAX_ZOOM = 5f

/**
 * The recent photos and videos one at a time over the whole screen, to look at before sending them: swiped through,
 * pinched larger, and selected with the same circle as in the grid.
 */
@Composable
internal fun RecentMediaPreview(
    media: List<RecentMedia>,
    initialIndex: Int,
    selected: List<Uri>,
    onToggle: (RecentMedia) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        BackHandler(onBack = onDismiss)
        val pagerState = rememberPagerState(initialPage = initialIndex) { media.size }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pagerState, key = { media[it].uri.toString() }, modifier = Modifier.fillMaxSize()) { page ->
                val item = media[page]
                if (item.isVideo) {
                    PreviewedVideo(item, isShown = pagerState.settledPage == page)
                } else {
                    PreviewedPhoto(item, isShown = pagerState.settledPage == page)
                }
            }
            val current = media.getOrNull(pagerState.currentPage) ?: return@Box
            val number = selected.indexOf(current.uri).takeIf { it >= 0 }?.plus(1)
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.4f)).statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(CompoundIcons.ArrowLeft(), contentDescription = stringResource(CommonStrings.action_back), tint = Color.White)
                }
                Spacer(modifier = Modifier.weight(1f))
                SelectionCircle(number, circleSize = 30.dp, onClick = { onToggle(current) })
            }
            Button(
                text = if (selected.isEmpty()) {
                    stringResource(R.string.screen_room_attachment_send_this)
                } else {
                    stringResource(R.string.screen_room_attachment_send_selected, selected.size)
                },
                onClick = {
                    if (selected.isEmpty()) onToggle(current)
                    onSend()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    // Above the player's buttons.
                    .padding(start = 16.dp, end = 16.dp, bottom = if (current.isVideo) 88.dp else 16.dp),
            )
        }
    }
}

@Composable
private fun PreviewedPhoto(item: RecentMedia, isShown: Boolean) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(isShown) {
        if (!isShown) {
            zoom = 1f
            offset = Offset.Zero
        }
    }
    AsyncImage(
        model = item.uri,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on a photo at its own size swipes to the next one.
                        if (event.changes.count { it.pressed } > 1 || zoom > 1f) {
                            zoom = (zoom * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            val limit = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                            val moved = offset + event.calculatePan()
                            offset = Offset(moved.x.coerceIn(-limit.x, limit.x), moved.y.coerceIn(-limit.y, limit.y))
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            },
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun PreviewedVideo(item: RecentMedia, isShown: Boolean) {
    val context = LocalContext.current
    val player = remember(item.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(item.uri))
            prepare()
        }
    }
    LaunchedEffect(isShown) { if (!isShown) player.pause() }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { 
            PlayerView(it).apply {
                setShowNextButton(false)
                setShowPreviousButton(false)
            } },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
    )
}

/** Selects on a tap anywhere near it. */
@Composable
internal fun SelectionCircle(number: Int?, circleSize: Dp, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(48.dp).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SelectionNumber(number, circleSize)
    }
}
