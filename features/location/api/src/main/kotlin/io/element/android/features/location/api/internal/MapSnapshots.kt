/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.location.api.internal

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import io.element.android.features.location.api.Location
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.map.DefaultMapRuntime
import org.maplibre.compose.map.MapSnapshotter
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position
import timber.log.Timber

/**
 * Telemat: map images drawn on the device, for providers without a static maps API.
 *
 * One image is drawn at a time, and the last ones are kept, so that scrolling through a chat doesn't draw them again.
 */
internal object MapSnapshots {
    data class Request(
        val styleUrl: String,
        val lat: Double,
        val lon: Double,
        val zoom: Double,
        val size: DpSize,
        val density: Float,
    ) {
        constructor(styleUrl: String, location: Location, zoom: Double, size: DpSize, density: Float) :
            this(styleUrl, location.lat, location.lon, zoom, size, density)
    }

    private const val MAX_IMAGES = 12
    private val images = LruCache<Request, ImageBitmap>(MAX_IMAGES)

    private val mutex = Mutex()
    private var snapshotter: Pair<String, MapSnapshotter>? = null

    fun cached(request: Request): ImageBitmap? = images[request]

    suspend fun draw(request: Request): Result<ImageBitmap> = withContext(Dispatchers.Main) {
        mutex.withLock {
            cached(request)?.let { return@withLock Result.success(it) }
            runCatchingExceptions {
                snapshotterFor(request.styleUrl).capture(request.size) {
                    cameraPosition = CameraPosition(
                        center = Position(longitude = request.lon, latitude = request.lat),
                        zoom = request.zoom,
                    )
                    density = Density(request.density)
                }
            }
                .onSuccess { images.put(request, it) }
                .onFailure {
                    Timber.w(it, "Failed to draw a map image")
                    // Start afresh next time, a style which failed to load is otherwise kept.
                    closeSnapshotter()
                }
        }
    }

    private fun snapshotterFor(styleUrl: String): MapSnapshotter {
        snapshotter?.let { (url, current) -> if (url == styleUrl) return current }
        closeSnapshotter()
        return DefaultMapRuntime.instance.createSnapshotter(BaseStyle.Uri(styleUrl)).also {
            snapshotter = styleUrl to it
        }
    }

    private fun closeSnapshotter() {
        snapshotter?.second?.close()
        snapshotter = null
    }
}
