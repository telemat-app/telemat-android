/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.api.telemat.WallpaperStrength
import io.element.android.libraries.matrix.api.telemat.holidayOrnament
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import java.time.LocalDate

/** The pixels of a tile for each dp. */
private const val TILE_SCALE = 3f

fun WallpaperStrength.opacity(): Float = when (this) {
    WallpaperStrength.Soft -> 0.35f
    WallpaperStrength.Medium -> 0.6f
    WallpaperStrength.Rich -> 1f
}

private const val FADE_IN_MILLIS = 350

/** How much is seen of the patch on the main page, where the title is right on it. */
private const val PATCH_OPACITY = 0.8f

/**
 * An ornament, repeated over the whole place on the app's own background, with its tiles shrunk by [zoom]; it fades away over
 * [fade] at the top and the bottom. It comes in softly, and over the one before it.
 */
@Composable
fun OrnamentLayer(
    ornament: Ornament?,
    strength: WallpaperStrength,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    fade: Dp = 0.dp,
) = Pattern(ornament, strength.opacity(), zoom, modifier) { ground ->
    val edge = fade.toPx()
    if (edge > 0f) {
        val clear = ground.copy(alpha = 0f)
        drawRect(Brush.verticalGradient(listOf(ground, clear), 0f, edge), size = Size(size.width, edge))
        val bottom = size.height - edge
        drawRect(Brush.verticalGradient(listOf(clear, ground), bottom, size.height), Offset(0f, bottom), Size(size.width, edge))
    }
}

/** A patch of the ornament of all chats behind the top of the main page, gone where the chats start. */
@Composable
fun OrnamentPatch(settings: AccountSettings, modifier: Modifier = Modifier) {
    val values by settings.flow.collectAsState()
    val hour = rememberHour()
    val groups = rememberOrnaments()
    val general = values.wallpaper.current(hour, groups)
    val ornament = groups.ornament(holidayOrnament(hour.toLocalDate()).takeIf { values.wallpaper.holidays } ?: general)
    Pattern(ornament, values.wallpaper.strength.opacity() * PATCH_OPACITY, zoom = 1f, modifier = modifier) { ground ->
        drawRect(Brush.verticalGradient(0.2f to ground.copy(alpha = 0f), 1f to ground))
    }
}

@Composable
private fun Pattern(
    ornament: Ornament?,
    opacity: Float,
    zoom: Float,
    modifier: Modifier,
    drawFade: DrawScope.(ground: Color) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val isLight = ElementTheme.isLightTheme
    val ground = ElementTheme.colors.bgCanvasDefault
    var shown by remember { mutableStateOf(ornament?.let { Ornaments.cachedTile(it, isLight) }) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(ornament, isLight) {
        val tile = ornament?.let { Ornaments.tile(context, it, isLight) }
        if (tile === shown) return@LaunchedEffect
        progress.snapTo(0f)
        before = shown
        shown = tile
        progress.animateTo(1f, tween(FADE_IN_MILLIS))
        before = null
    }
    val shownBrush = remember(shown) { shown?.toBrush() }
    val beforeBrush = remember(before) { before?.toBrush() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val scale = density / TILE_SCALE * zoom
                fun draw(pattern: ShaderBrush?, alpha: Float) {
                    if (pattern != null && alpha > 0f) scale(scale, pivot = Offset.Zero) { drawRect(pattern, size = size / scale, alpha = alpha) }
                }
                draw(beforeBrush, opacity * (1f - progress.value))
                draw(shownBrush, opacity * progress.value)
                drawFade(ground)
            }
    )
}

private fun ImageBitmap.toBrush() = ShaderBrush(ImageShader(this, TileMode.Repeated, TileMode.Repeated))

/** Today, kept so when a chat is opened again the day after. */
@Composable
fun rememberToday(): LocalDate = rememberHour().toLocalDate()

/** The hour it is now, updated as the next one comes. */
@Composable
fun rememberHour(): LocalDateTime {
    fun now() = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS)
    var hour by remember { mutableStateOf(now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                hour = now()
                delay(Duration.between(LocalDateTime.now(), hour.plusHours(1)).toMillis().coerceAtLeast(1_000))
            }
        }
    }
    return hour
}
