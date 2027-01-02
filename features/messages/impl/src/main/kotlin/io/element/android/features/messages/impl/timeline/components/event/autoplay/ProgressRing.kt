/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event.autoplay

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/** From this share of the radius on, a finger is on the ring of a video message rather than on the video. */
private const val RING_FROM = 0.78f

/** Whether a point of a circle of this [size] is on its ring. */
fun isOnRing(x: Float, y: Float, size: Float): Boolean = hypot(x - size / 2, y - size / 2) >= size / 2 * RING_FROM

/**
 * How far in the video a point on the ring is, from 0 to 1, clockwise from the top. Dragged over the top, it stays at the
 * end, or the start, it was at, rather than jumping to the other. The same as the web's progressRing.ts.
 */
fun ringProgress(x: Float, y: Float, size: Float, previous: Float): Float {
    val turn = atan2(x - size / 2, size / 2 - y) / (2 * PI.toFloat())
    val progress = if (turn < 0) turn + 1 else turn
    return when {
        progress - previous > 0.5f -> 0f
        previous - progress > 0.5f -> 1f
        else -> progress
    }
}
