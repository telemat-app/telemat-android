/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.matrix.api.telemat.WallpaperStrength
import java.time.Duration
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The pixels of a tile for each dp. */
private const val TILE_SCALE = 3f

fun WallpaperStrength.opacity(): Float = when (this) {
    WallpaperStrength.Soft -> 0.35f
    WallpaperStrength.Medium -> 0.6f
    WallpaperStrength.Rich -> 1f
}

/** The colour an ornament is drawn on. */
val Ornament.ground: Color
    @Composable get() = Color(if (ElementTheme.isLightTheme) lightGround else darkGround)

/** An ornament, repeated over the whole place, with its tiles shrunk by [zoom]; it fades into its ground over [fade] at the top and the bottom. */
@Composable
fun OrnamentLayer(
    ornament: Ornament,
    strength: WallpaperStrength,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    fade: Dp = 0.dp,
) {
    val resources = LocalContext.current.resources
    val drawable = if (ElementTheme.isLightTheme) ornament.light else ornament.dark
    val tile by produceState<ImageBitmap?>(null, drawable) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeResource(resources, drawable)?.asImageBitmap() }
    }
    val brush = remember(tile) { tile?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) } }
    val ground = ornament.ground
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(ground)
                val pattern = brush ?: return@drawBehind
                val scale = density / TILE_SCALE * zoom
                scale(scale, pivot = Offset.Zero) {
                    drawRect(pattern, size = size / scale, alpha = strength.opacity())
                }
                val edge = fade.toPx()
                if (edge > 0f) {
                    val clear = ground.copy(alpha = 0f)
                    drawRect(Brush.verticalGradient(listOf(ground, clear), 0f, edge), size = Size(size.width, edge))
                    val bottom = size.height - edge
                    drawRect(Brush.verticalGradient(listOf(clear, ground), bottom, size.height), Offset(0f, bottom), Size(size.width, edge))
                }
            }
    )
}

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
