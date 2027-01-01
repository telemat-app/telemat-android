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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.matrix.api.telemat.WallpaperStrength
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Whether there's an ornament behind what's shown: what's written right on the ground needs one of its own then. */
val LocalIsOnWallpaper = staticCompositionLocalOf { false }

/** The pixels of a tile for each dp. */
private const val TILE_SCALE = 3f

fun WallpaperStrength.opacity(): Float = when (this) {
    WallpaperStrength.Soft -> 0.4f
    WallpaperStrength.Medium -> 0.7f
    WallpaperStrength.Rich -> 1f
}

/** An ornament, repeated over the whole place, with its tiles shrunk by [zoom]. */
@Composable
fun OrnamentLayer(
    ornament: Ornament,
    strength: WallpaperStrength,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
) {
    val resources = LocalContext.current.resources
    val drawable = if (ElementTheme.isLightTheme) ornament.light else ornament.dark
    val tile by produceState<ImageBitmap?>(null, drawable) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeResource(resources, drawable)?.asImageBitmap() }
    }
    val brush = remember(tile) { tile?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) } }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val pattern = brush ?: return@drawBehind
                val scale = density / TILE_SCALE * zoom
                scale(scale, pivot = Offset.Zero) {
                    drawRect(pattern, size = size / scale, alpha = strength.opacity())
                }
            }
    )
}

/** Today, kept so when a chat is opened again the day after. */
@Composable
fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose {}
    }
    return today
}
