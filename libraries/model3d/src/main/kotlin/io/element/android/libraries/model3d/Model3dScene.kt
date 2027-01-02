/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.model3d

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

private const val FIELD_OF_VIEW = (45 * Math.PI / 180).toFloat()

/**
 * Where a model is looked at from: around it and above it, in radians, how much closer than where the whole of it is
 * seen, and what's in the middle, from its own middle.
 */
data class Model3dCamera(
    val azimuth: Float = 0.6f,
    val elevation: Float = 0.45f,
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
)

/** A model as it's drawn: its colours, middle and size. The same as the web's telemat/model3d/render.ts. */
class Model3dScene(val model: Model3d) {
    private val center = FloatArray(3)
    val radius: Float
    val colors: ByteArray

    init {
        // Whatever few points are far off, as scans have them.
        var squares = 0f
        for (axis in 0..2) {
            val (low, high) = range(0.01f) { model.positions[it * 3 + axis] }
            center[axis] = (low + high) / 2
            squares += (high - low) * (high - low)
        }
        radius = (sqrt(squares) / 2).takeIf { it > 0 } ?: 1f
        colors = model.colors ?: madeUpColors()
    }

    private fun range(leftOut: Float, value: (Int) -> Float): Pair<Float, Float> {
        val step = max(1, model.pointCount / 20_000)
        val sample = FloatArray((model.pointCount + step - 1) / step) { value(it * step) }.apply { sort() }
        return sample[(sample.lastIndex * leftOut).toInt()] to sample[ceil(sample.lastIndex * (1 - leftOut)).toInt()]
    }

    /** By how strongly a point reflected, or by height; grey for a surface. */
    private fun madeUpColors(): ByteArray {
        val result = ByteArray(model.positions.size)
        if (model.triangles != null) return result.apply { fill(200.toByte()) }
        val axis = if (model.isYUp) 1 else 2
        val value = { i: Int -> model.intensities?.get(i) ?: model.positions[i * 3 + axis] }
        val (low, high) = range(0.02f, value)
        val size = (high - low).takeIf { it > 0 } ?: 1f
        for (i in 0 until model.pointCount) ramp((value(i) - low) / size).copyInto(result, i * 3)
        return result
    }

    /** The directions of the screen in the model: right, up and towards the viewer. */
    private fun axes(camera: Model3dCamera): Array<FloatArray> {
        fun turn(x: Float, y: Float, z: Float) = if (model.isYUp) floatArrayOf(x, z, -y) else floatArrayOf(x, y, z)
        val back = turn(sin(camera.azimuth) * cos(camera.elevation), -cos(camera.azimuth) * cos(camera.elevation), sin(camera.elevation))
        val right = turn(cos(camera.azimuth), sin(camera.azimuth), 0f)
        return arrayOf(right, cross(back, right), back)
    }

    private fun distance(camera: Model3dCamera) = radius / sin(FIELD_OF_VIEW / 2) / camera.zoom * 0.85f

    /** Moves what's in the middle by a part of the screen's height. */
    fun pan(camera: Model3dCamera, dx: Float, dy: Float): Model3dCamera {
        val (right, up) = axes(camera)
        val size = 2 * distance(camera) * tan(FIELD_OF_VIEW / 2)
        fun moved(k: Int) = (-dx * right[k] + dy * up[k]) * size
        return camera.copy(x = camera.x + moved(0), y = camera.y + moved(1), z = camera.z + moved(2))
    }

    /**
     * @param matrix from the model to the screen, as OpenGL takes it.
     * @param pointSize how large a point is a unit away, in pixels: about as they're apart, so that a surface looks closed.
     */
    class View(val matrix: FloatArray, val eye: FloatArray, val pointSize: Float)

    fun view(camera: Model3dCamera, width: Int, height: Int): View {
        val (right, up, back) = axes(camera)
        val distance = distance(camera)
        val target = floatArrayOf(camera.x, camera.y, camera.z)
        val eye = FloatArray(3) { center[it] + target[it] + back[it] * distance }
        // A narrow screen sees the whole of it too.
        val focal = 1 / tan(FIELD_OF_VIEW / 2) * min(1f, width.toFloat() / height)
        val near = distance * 0.01f
        val far = distance + radius * 20
        val depth = (far + near) / (near - far)
        val shift = 2 * far * near / (near - far)
        val sx = focal * height / width
        val matrix = FloatArray(16)
        for (k in 0..2) {
            matrix[k * 4] = right[k] * sx
            matrix[k * 4 + 1] = up[k] * focal
            matrix[k * 4 + 2] = back[k] * depth
            matrix[k * 4 + 3] = -back[k]
        }
        matrix[12] = -dot(right, eye) * sx
        matrix[13] = -dot(up, eye) * focal
        matrix[14] = -dot(back, eye) * depth + shift
        matrix[15] = dot(back, eye)
        val spacing = radius / sqrt(max(1, model.pointCount) / 4f)
        return View(matrix, eye, spacing * focal * height * 0.6f)
    }

    /** A picture of it, for before it's opened, drawn without the graphics chip. */
    fun toBitmap(width: Int, height: Int): Bitmap {
        val pixels = IntArray(width * height) { BACKGROUND }
        val depths = FloatArray(width * height) { Float.MAX_VALUE }
        val view = view(Model3dCamera(), width, height)
        val m = view.matrix
        val p = model.positions
        val count = model.pointCount
        // Each point on the screen, and how far it is.
        val sx = FloatArray(count)
        val sy = FloatArray(count)
        val sw = FloatArray(count)
        for (i in 0 until count) {
            val (x, y, z) = Triple(p[i * 3], p[i * 3 + 1], p[i * 3 + 2])
            val w = m[3] * x + m[7] * y + m[11] * z + m[15]
            sw[i] = w
            sx[i] = ((m[0] * x + m[4] * y + m[8] * z + m[12]) / w + 1) / 2 * width
            sy[i] = (1 - (m[1] * x + m[5] * y + m[9] * z + m[13]) / w) / 2 * height
        }
        fun put(x: Int, y: Int, depth: Float, color: Int) {
            val at = y * width + x
            if (depth < depths[at]) {
                depths[at] = depth
                pixels[at] = color
            }
        }
        val triangles = model.triangles
        if (triangles == null) {
            for (i in 0 until count) {
                if (sw[i] <= 0) continue
                val half = ((view.pointSize / sw[i]).coerceIn(1.5f, 24f) / 2)
                for (y in max(0, (sy[i] - half).roundToInt())..min(height - 1, (sy[i] + half).roundToInt() - 1)) {
                    for (x in max(0, (sx[i] - half).roundToInt())..min(width - 1, (sx[i] + half).roundToInt() - 1)) put(x, y, sw[i], colorOf(i, 1f))
                }
            }
        } else {
            for (t in triangles.indices step 3) {
                val (a, b, c) = Triple(triangles[t], triangles[t + 1], triangles[t + 2])
                if (sw[a] <= 0 || sw[b] <= 0 || sw[c] <= 0) continue
                val area = (sx[b] - sx[a]) * (sy[c] - sy[a]) - (sx[c] - sx[a]) * (sy[b] - sy[a])
                if (abs(area) < 1e-6f) continue
                val color = colorOf(a, 0.25f + 0.75f * facing(a, b, c, view.eye))
                val rows = max(0, minOf(sy[a], sy[b], sy[c]).toInt())..min(height - 1, maxOf(sy[a], sy[b], sy[c]).toInt())
                val columns = max(0, minOf(sx[a], sx[b], sx[c]).toInt())..min(width - 1, maxOf(sx[a], sx[b], sx[c]).toInt())
                for (y in rows) {
                    for (x in columns) {
                        val u = ((sx[b] - x) * (sy[c] - y) - (sx[c] - x) * (sy[b] - y)) / area
                        val v = ((sx[c] - x) * (sy[a] - y) - (sx[a] - x) * (sy[c] - y)) / area
                        if (u >= 0 && v >= 0 && u + v <= 1) put(x, y, u * sw[a] + v * sw[b] + (1 - u - v) * sw[c], color)
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun colorOf(point: Int, light: Float): Int {
        fun part(k: Int) = ((colors[point * 3 + k].toInt() and 255) * light).toInt()
        return 0xFF shl 24 or (part(0) shl 16) or (part(1) shl 8) or part(2)
    }

    /** How much a triangle faces the viewer. */
    private fun facing(a: Int, b: Int, c: Int, eye: FloatArray): Float {
        val p = model.positions
        fun between(from: Int, to: Int) = FloatArray(3) { p[to * 3 + it] - p[from * 3 + it] }
        val normal = cross(between(a, b), between(a, c))
        val toEye = FloatArray(3) { eye[it] - p[a * 3 + it] }
        val size = sqrt(dot(normal, normal) * dot(toEye, toEye))
        return if (size > 0) abs(dot(normal, toEye)) / size else 0f
    }

    companion object {
        /** What the models are on, in both themes: colours of scans are mostly dark ones. */
        const val BACKGROUND = 0xFF212429.toInt()

        /** Blue to red by way of green, for what has no colours of its own. */
        internal fun ramp(share: Float): ByteArray {
            val t = share.coerceIn(0f, 1f) * 4
            fun level(x: Float) = (255 * (0.15f + 0.85f * x.coerceIn(0f, 1f))).roundToInt().toByte()
            return byteArrayOf(level(t - 2), level(if (t < 2) t else 4 - t), level(2 - t))
        }

        private fun dot(a: FloatArray, b: FloatArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        private fun cross(a: FloatArray, b: FloatArray) =
            floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    }
}
