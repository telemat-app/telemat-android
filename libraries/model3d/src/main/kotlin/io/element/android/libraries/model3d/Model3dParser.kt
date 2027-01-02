/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.model3d

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * A point cloud or a 3D model.
 *
 * @param positions three numbers a point, from the first point on, as the coordinates of a map don't fit in 32 bits.
 * @param colors red, green and blue a point, if the file has colours.
 * @param intensities how strongly each point reflected, if the file says so.
 * @param triangles three points a triangle; null for a point cloud.
 * @param isYUp whether up is the second number of a point instead of the third.
 */
class Model3d(
    val positions: FloatArray,
    val colors: ByteArray? = null,
    val intensities: FloatArray? = null,
    val triangles: IntArray? = null,
    val isYUp: Boolean = false,
) {
    val pointCount get() = positions.size / 3

    /** What it has, in words. */
    val description: String
        get() = triangles?.let { "%,d triangles".format(Locale.US, it.size / 3) } ?: "%,d points".format(Locale.US, pointCount)
}

/**
 * Reads point clouds and 3D models: PLY, PCD, XYZ, STL and OBJ, text and binary. The same as the web's
 * telemat/model3d/parse.ts, with the same tests.
 */
object Model3dParser {
    private val EXTENSION = Regex("\\.(ply|pcd|xyz|stl|obj)$", RegexOption.IGNORE_CASE)

    /** More points than these aren't told apart on a phone: every second, third... is taken. */
    private const val MAX_POINTS = 2_000_000
    private const val HEADER_BYTES = 65_536

    /** The kind of 3D file it is by its name, null for another file. */
    fun kindOf(fileName: String?): String? = fileName?.let { EXTENSION.find(it) }?.groupValues?.get(1)?.lowercase()

    /** @throws IllegalArgumentException when it isn't such a file, or has no points. */
    fun parse(bytes: ByteArray, kind: String): Model3d = when (kind) {
        "ply" -> parsePly(bytes)
        "pcd" -> parsePcd(bytes)
        "xyz" -> parseXyz(bytes)
        "stl" -> parseStl(bytes)
        "obj" -> parseObj(bytes)
        else -> throw IllegalArgumentException("Not a 3D file")
    }.also { require(it.positions.isNotEmpty()) { "It has no points" } }

    /** Gathers points, leaving out those that are nowhere. */
    private class Points(size: Int, hasColors: Boolean, hasIntensities: Boolean, hasTriangles: Boolean) {
        private val positions = FloatArray(size * 3)
        private val colors = if (hasColors) ByteArray(size * 3) else null
        private val intensities = if (hasIntensities && !hasColors) FloatArray(size) else null

        // Where each point of the file went, for the triangles; -1 for one left out.
        private val indices = if (hasTriangles) IntArray(size) { -1 } else null
        private var origin: DoubleArray? = null
        private var count = 0

        fun add(index: Int, x: Double, y: Double, z: Double, r: Int = 0, g: Int = 0, b: Int = 0, intensity: Float = 0f) {
            if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return
            val from = origin ?: doubleArrayOf(x, y, z).also { origin = it }
            val at = count * 3
            positions[at] = (x - from[0]).toFloat()
            positions[at + 1] = (y - from[1]).toFloat()
            positions[at + 2] = (z - from[2]).toFloat()
            colors?.let {
                it[at] = r.toByte()
                it[at + 1] = g.toByte()
                it[at + 2] = b.toByte()
            }
            intensities?.set(count, intensity)
            indices?.set(index, count)
            count++
        }

        fun build(faces: Ints? = null, isYUp: Boolean = false): Model3d {
            val triangles = if (faces != null && indices != null) {
                val result = Ints()
                for (i in 0 until faces.size step 3) {
                    val corners = IntArray(3) { indices.getOrElse(faces[i + it]) { -1 } }
                    if (corners.all { it >= 0 }) corners.forEach(result::add)
                }
                result.toArray().takeIf { it.isNotEmpty() }
            } else {
                null
            }
            return Model3d(positions.copyOf(count * 3), colors?.copyOf(count * 3), intensities?.copyOf(count), triangles, isYUp)
        }
    }

    /** A growing list of ints, without an object for each. */
    private class Ints {
        private var values = IntArray(1024)
        var size = 0
            private set

        fun add(value: Int) {
            if (size == values.size) values = values.copyOf(size * 2)
            values[size++] = value
        }

        operator fun get(index: Int) = values[index]
        fun toArray(): IntArray = values.copyOf(size)
    }

    private fun strideFor(count: Int, hasFaces: Boolean = false) = if (hasFaces) 1 else (count + MAX_POINTS - 1).div(MAX_POINTS).coerceAtLeast(1)

    /** The end of the line that starts with [word]. */
    private fun headerEnd(bytes: ByteArray, word: String): Int {
        val head = String(bytes, 0, minOf(bytes.size, HEADER_BYTES), Charsets.ISO_8859_1)
        val at = Regex("^$word", RegexOption.MULTILINE).find(head)?.range?.first ?: -1
        val end = if (at < 0) -1 else head.indexOf('\n', at)
        require(end >= 0) { "The file's header is incomplete" }
        return end + 1
    }

    private val WHITESPACE = Regex("\\s+")
    private fun String.words() = trim().split(WHITESPACE)

    /** Reads numbers one after the other, whatever their type. */
    private interface Reader {
        fun next(type: String): Double
    }

    private class TextReader(private val bytes: ByteArray, private var at: Int) : Reader {
        override fun next(type: String): Double {
            while (at < bytes.size && bytes[at] <= 32) at++
            require(at < bytes.size) { "The file ends too early" }
            val from = at
            while (at < bytes.size && bytes[at] > 32) at++
            return String(bytes, from, at - from, Charsets.ISO_8859_1).toDoubleOrNull() ?: Double.NaN
        }
    }

    private class BinaryReader(private val buffer: ByteBuffer) : Reader {
        override fun next(type: String): Double {
            val at = buffer.position()
            require(at + sizeOf(type) <= buffer.limit()) { "The file ends too early" }
            buffer.position(at + sizeOf(type))
            return buffer.scalar(at, type)
        }
    }

    private fun sizeOf(type: String): Int = when (type) {
        "char", "int8", "uchar", "uint8" -> 1
        "short", "int16", "ushort", "uint16" -> 2
        "int", "int32", "uint", "uint32", "float", "float32" -> 4
        "double", "float64" -> 8
        else -> throw IllegalArgumentException("Unknown type $type")
    }

    private fun ByteBuffer.scalar(at: Int, type: String): Double = when (type) {
        "char", "int8" -> get(at).toDouble()
        "uchar", "uint8" -> (get(at).toInt() and 0xFF).toDouble()
        "short", "int16" -> getShort(at).toDouble()
        "ushort", "uint16" -> (getShort(at).toInt() and 0xFFFF).toDouble()
        "int", "int32" -> getInt(at).toDouble()
        "uint", "uint32" -> (getInt(at).toLong() and 0xFFFFFFFFL).toDouble()
        "float", "float32" -> getFloat(at).toDouble()
        "double", "float64" -> getDouble(at)
        else -> throw IllegalArgumentException("Unknown type $type")
    }

    /** @param lengthType the type of a list's length; null for a single value. */
    private class PlyProperty(val name: String, val type: String, val lengthType: String?)
    private class PlyElement(val name: String, val count: Int) {
        val properties = mutableListOf<PlyProperty>()
    }

    private fun parsePly(bytes: ByteArray): Model3d {
        val start = headerEnd(bytes, "end_header")
        val lines = String(bytes, 0, start, Charsets.ISO_8859_1).lines()
        require(lines.first().trim() == "ply") { "Not a PLY file" }
        var format = "ascii"
        val elements = mutableListOf<PlyElement>()
        for (words in lines.map { it.words() }) {
            when {
                words[0] == "format" -> format = words[1]
                words[0] == "element" -> elements += PlyElement(words[1], words[2].toInt())
                words[0] == "property" && words[1] == "list" -> elements.last().properties += PlyProperty(words[4], words[3], words[2])
                words[0] == "property" -> elements.last().properties += PlyProperty(words[2], words[1], null)
            }
        }
        val vertices = requireNotNull(elements.find { it.name == "vertex" }) { "It has no points" }
        fun find(vararg names: String) = vertices.properties.indexOfFirst { it.name in names }
        val (x, y, z) = listOf(find("x"), find("y"), find("z"))
        require(x >= 0 && y >= 0 && z >= 0) { "Its points have no coordinates" }
        val (r, g, b) = listOf(find("red", "r", "diffuse_red"), find("green", "g", "diffuse_green"), find("blue", "b", "diffuse_blue"))
        val hasColors = r >= 0 && g >= 0 && b >= 0
        // Written as 0 to 1 by some.
        val colorScale = if (hasColors && vertices.properties[r].type.let { it.startsWith("float") || it.startsWith("double") }) 255 else 1
        val intensity = find("intensity", "scalar_Intensity", "scalar_intensity", "reflectance")
        val hasFaces = elements.any { it.name == "face" && it.count > 0 }
        val stride = strideFor(vertices.count, hasFaces)
        val points = Points((vertices.count + stride - 1) / stride, hasColors, intensity >= 0, hasFaces)
        val faces = Ints()
        val reader = if (format == "ascii") {
            TextReader(bytes, start)
        } else {
            val order = if (format == "binary_little_endian") ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
            BinaryReader(ByteBuffer.wrap(bytes).order(order).apply { position(start) })
        }
        for (element in elements) {
            val isFace = element.name == "face"
            val values = DoubleArray(element.properties.size)
            for (i in 0 until element.count) {
                element.properties.forEachIndexed { p, property ->
                    if (property.lengthType == null) {
                        values[p] = reader.next(property.type)
                        return@forEachIndexed
                    }
                    val isCorners = isFace && (property.name == "vertex_index" || property.name == "vertex_indices")
                    var first = 0
                    var last = 0
                    for (k in 0 until reader.next(property.lengthType).toInt()) {
                        val corner = reader.next(property.type).toInt()
                        if (!isCorners) continue
                        // A face of more corners is a fan of triangles.
                        if (k == 0) {
                            first = corner
                        } else if (k >= 2) {
                            faces.add(first)
                            faces.add(last)
                            faces.add(corner)
                        }
                        last = corner
                    }
                }
                if (element === vertices && i % stride == 0) {
                    fun color(at: Int) = if (hasColors) (values[at] * colorScale).toInt() else 0
                    points.add(i, values[x], values[y], values[z], color(r), color(g), color(b), if (intensity >= 0) values[intensity].toFloat() else 0f)
                }
            }
            if (isFace || (element === vertices && !hasFaces)) break
        }
        return points.build(faces)
    }

    private fun parsePcd(bytes: ByteArray): Model3d {
        val start = headerEnd(bytes, "DATA")
        val header = String(bytes, 0, start, Charsets.ISO_8859_1).lines().map { it.words() }.associate { it[0] to it.drop(1) }
        val fields = header["FIELDS"].orEmpty()
        val sizes = header["SIZE"].orEmpty().map { it.toInt() }
        val types = header["TYPE"].orEmpty()
        val counts = header["COUNT"]?.map { it.toInt() } ?: fields.map { 1 }
        val count = header["POINTS"]?.first()?.toInt() ?: ((header["WIDTH"]?.first()?.toInt() ?: 0) * (header["HEIGHT"]?.first()?.toInt() ?: 1))
        val (x, y, z) = listOf("x", "y", "z").map { fields.indexOf(it) }
        require(x >= 0 && y >= 0 && z >= 0 && count > 0) { "It has no points" }
        val rgb = fields.indexOfFirst { it == "rgb" || it == "rgba" }
        val intensity = fields.indexOf("intensity")
        val stride = strideFor(count)
        val points = Points((count + stride - 1) / stride, rgb >= 0, intensity >= 0, false)
        val layout = header.getValue("DATA").first()

        fun add(i: Int, value: (Int) -> Double) {
            // The colour is three bytes of one number, which some write as a float.
            val packed = when {
                rgb < 0 -> 0
                types[rgb] == "F" -> value(rgb).toFloat().toRawBits()
                else -> value(rgb).toLong().toInt()
            }
            val strength = if (intensity >= 0) value(intensity).toFloat() else 0f
            points.add(i, value(x), value(y), value(z), packed shr 16 and 255, packed shr 8 and 255, packed and 255, strength)
        }

        if (layout == "ascii") {
            val reader = TextReader(bytes, start)
            val values = DoubleArray(fields.size)
            for (i in 0 until count) {
                for (f in fields.indices) repeat(counts[f]) { values[f] = reader.next("") }
                if (i % stride == 0) add(i) { values[it] }
            }
            return points.build()
        }

        val offsets = IntArray(fields.size)
        var pointSize = 0
        for (f in fields.indices) {
            offsets[f] = pointSize
            pointSize += sizes[f] * counts[f]
        }
        val isCompressed = layout == "binary_compressed"
        val data = if (isCompressed) {
            val lengths = ByteBuffer.wrap(bytes, start, 8).order(ByteOrder.LITTLE_ENDIAN)
            decompressLzf(bytes, start + 8, lengths.getInt(), lengths.getInt())
        } else {
            bytes.copyOfRange(start, bytes.size)
        }
        require(data.size >= count.toLong() * pointSize) { "The file ends too early" }
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val names = mapOf("F4" to "float", "F8" to "double", "U1" to "uchar", "U2" to "ushort", "U4" to "uint", "I1" to "char", "I2" to "short", "I4" to "int")
        val kinds = fields.indices.map { names.getValue(types[it] + sizes[it]) }
        for (i in 0 until count step stride) {
            // Compressed, each field of all points comes after the other.
            add(i) { f -> buffer.scalar(if (isCompressed) offsets[f] * count + i * sizes[f] * counts[f] else i * pointSize + offsets[f], kinds[f]) }
        }
        return points.build()
    }

    /** LZF, which PCD files are compressed with. */
    internal fun decompressLzf(input: ByteArray, start: Int, length: Int, size: Int): ByteArray {
        val output = ByteArray(size)
        val end = start + length
        var from = start
        var to = 0
        while (from < end) {
            val control = input[from++].toInt() and 255
            if (control < 32) {
                input.copyInto(output, to, from, from + control + 1)
                from += control + 1
                to += control + 1
                continue
            }
            var run = control shr 5
            if (run == 7) run += input[from++].toInt() and 255
            var source = to - ((control and 31) shl 8) - (input[from++].toInt() and 255) - 1
            require(source >= 0) { "The file is damaged" }
            repeat(run + 2) { output[to++] = output[source++] }
        }
        return output
    }

    private val SEPARATOR = Regex("[\\s,;]+")

    private fun parseXyz(bytes: ByteArray): Model3d {
        val rows = String(bytes, Charsets.ISO_8859_1).lineSequence()
            .map { line -> line.trim().split(SEPARATOR).map { it.toDoubleOrNull() ?: Double.NaN } }
            .filter { row -> row.size >= 3 && row.take(3).all { it.isFinite() } }
            .toList()
        val hasColors = rows.isNotEmpty() && rows.all { row -> row.size >= 6 && row.subList(3, 6).all { it in 0.0..255.0 } }
        val hasIntensities = rows.isNotEmpty() && rows.all { it.size == 4 }
        val points = Points(rows.size, hasColors, hasIntensities, false)
        rows.forEachIndexed { i, row ->
            fun color(at: Int) = if (hasColors) row[at].toInt() else 0
            points.add(i, row[0], row[1], row[2], color(3), color(4), color(5), if (hasIntensities) row[3].toFloat() else 0f)
        }
        return points.build()
    }

    private val STL_CORNER = Regex("vertex\\s+(\\S+)\\s+(\\S+)\\s+(\\S+)")

    private fun inOrder(count: Int) = Ints().apply { repeat(count, ::add) }

    private fun parseStl(bytes: ByteArray): Model3d {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = if (bytes.size >= 84) buffer.getInt(80) else 0
        // Binary ones may start with "solid" too, but their length says what they are.
        if (count > 0 && bytes.size >= 84 + count * 50L && bytes.size < 84 + (count + 1) * 50L) {
            val points = Points(count * 3, false, false, true)
            for (i in 0 until count * 3) {
                val at = 84 + i / 3 * 50 + 12 + i % 3 * 12
                points.add(i, buffer.getFloat(at).toDouble(), buffer.getFloat(at + 4).toDouble(), buffer.getFloat(at + 8).toDouble())
            }
            return points.build(inOrder(count * 3))
        }
        val corners = STL_CORNER.findAll(String(bytes, Charsets.ISO_8859_1)).toList()
        val points = Points(corners.size, false, false, true)
        corners.forEachIndexed { i, corner ->
            val (x, y, z) = corner.destructured.toList().map { it.toDoubleOrNull() ?: Double.NaN }
            points.add(i, x, y, z)
        }
        return points.build(inOrder(corners.size))
    }

    private fun parseObj(bytes: ByteArray): Model3d {
        val vertices = mutableListOf<DoubleArray>()
        val faces = Ints()
        String(bytes, Charsets.ISO_8859_1).lineSequence().map { it.words() }.forEach { words ->
            when (words[0]) {
                "v" -> vertices += DoubleArray(words.size - 1) { words[it + 1].toDoubleOrNull() ?: Double.NaN }
                "f" -> {
                    // "vertex/texture/normal", from 1, or back from the last one.
                    val corners = words.drop(1).map { it.substringBefore('/').toInt() }.map { if (it < 0) vertices.size + it else it - 1 }
                    for (k in 2 until corners.size) {
                        faces.add(corners[0])
                        faces.add(corners[k - 1])
                        faces.add(corners[k])
                    }
                }
            }
        }
        val hasColors = vertices.isNotEmpty() && vertices.all { it.size >= 6 }
        val points = Points(vertices.size, hasColors, false, true)
        vertices.forEachIndexed { i, vertex ->
            if (vertex.size < 3) return@forEachIndexed
            fun color(at: Int) = if (hasColors) (vertex[at] * 255).toInt() else 0
            points.add(i, vertex[0], vertex[1], vertex[2], color(3), color(4), color(5))
        }
        return points.build(faces, isYUp = true)
    }
}
