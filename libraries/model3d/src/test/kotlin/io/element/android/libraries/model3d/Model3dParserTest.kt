/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.model3d

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The same cases are in the web's model3d/parse.test.ts. */
class Model3dParserTest {
    private fun parse(text: String, kind: String) = Model3dParser.parse(text.toByteArray(), kind)

    private fun withBinary(header: String, size: Int, write: ByteBuffer.() -> Unit) =
        header.toByteArray() + ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(write).array()

    private val plyColors = listOf("x", "y", "z").joinToString("") { "property float $it\n" } +
        listOf("red", "green", "blue").joinToString("") { "property uchar $it\n" }

    @Test
    fun `its files are known by their names`() {
        assertThat(Model3dParser.kindOf("scan_20270102.PLY")).isEqualTo("ply")
        assertThat(Model3dParser.kindOf("notes.txt")).isNull()
        assertThat(Model3dParser.kindOf(null)).isNull()
    }

    @Test
    fun `a binary PLY with colours, from its first point on`() {
        val header = "ply\nformat binary_little_endian 1.0\nelement vertex 2\n${plyColors}end_header\n"
        val model = Model3dParser.parse(
            withBinary(header, 30) {
                putFloat(500000f).putFloat(1f).putFloat(2f).put(10).put(20).put(30)
                putFloat(500001f).putFloat(3f).putFloat(5f).put(40).put(50).put(200.toByte())
            },
            "ply",
        )
        assertThat(model.positions.toList()).containsExactly(0f, 0f, 0f, 1f, 2f, 3f).inOrder()
        assertThat(model.colors!!.map { it.toInt() and 255 }).containsExactly(10, 20, 30, 40, 50, 200).inOrder()
        assertThat(model.triangles).isNull()
        assertThat(model.description).isEqualTo("2 points")
    }

    @Test
    fun `a text PLY with faces, which become triangles`() {
        val model = parse(
            "ply\nformat ascii 1.0\ncomment a square\nelement vertex 4\nproperty double x\nproperty double y\nproperty double z\n" +
                "element face 1\nproperty list uchar int vertex_indices\nend_header\n0 0 0\n1 0 0\n1 1 0\n0 1 0\n4 0 1 2 3\n",
            "ply",
        )
        assertThat(model.triangles!!.toList()).containsExactly(0, 1, 2, 0, 2, 3).inOrder()
    }

    @Test
    fun `a text PCD with packed colours, leaving out points that are nowhere`() {
        val model = parse(
            "# .PCD v.7\nVERSION .7\nFIELDS x y z rgb\nSIZE 4 4 4 4\nTYPE F F F U\nCOUNT 1 1 1 1\nWIDTH 3\nHEIGHT 1\n" +
                "POINTS 3\nDATA ascii\n1 1 1 16711680\nnan nan nan 0\n2 2 2 255\n",
            "pcd",
        )
        assertThat(model.positions.toList()).containsExactly(0f, 0f, 0f, 1f, 1f, 1f).inOrder()
        assertThat(model.colors!!.map { it.toInt() and 255 }).containsExactly(255, 0, 0, 0, 0, 255).inOrder()
    }

    @Test
    fun `a compressed PCD, where each field of all points comes after the other`() {
        val header = "VERSION .7\nFIELDS x y z intensity\nSIZE 4 4 4 4\nTYPE F F F F\nCOUNT 1 1 1 1\nWIDTH 2\nHEIGHT 1\nPOINTS 2\nDATA binary_compressed\n"
        val model = Model3dParser.parse(
            withBinary(header, 8 + 33) {
                putInt(33).putInt(32)
                // One run of 32 bytes as they are.
                put(31)
                listOf(0f, 1f, 0f, 2f, 0f, 3f, 7f, 9f).forEach(::putFloat)
            },
            "pcd",
        )
        assertThat(model.positions.toList()).containsExactly(0f, 0f, 0f, 1f, 2f, 3f).inOrder()
        assertThat(model.intensities!!.toList()).containsExactly(7f, 9f).inOrder()
    }

    @Test
    fun `what repeats is decompressed`() {
        // "abc", then 6 bytes from 3 back.
        val input = byteArrayOf(2, 97, 98, 99, (4 shl 5).toByte(), 2)
        assertThat(Model3dParser.decompressLzf(input, 0, input.size, 9).decodeToString()).isEqualTo("abcabcabc")
    }

    @Test
    fun `STL, text and binary`() {
        val solid = "solid x\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid"
        assertThat(parse(solid, "stl").triangles!!.toList()).containsExactly(0, 1, 2).inOrder()
        val binary = withBinary("solid but binary".padEnd(80), 54) {
            putInt(1)
            listOf(0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).forEach(::putFloat)
        }
        assertThat(Model3dParser.parse(binary, "stl").positions.toList()).containsExactly(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f).inOrder()
    }

    @Test
    fun `OBJ, with corners counted from the end too`() {
        val model = parse("v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1/1/1 2//1 -1\n", "obj")
        assertThat(model.triangles!!.toList()).containsExactly(0, 1, 2).inOrder()
        assertThat(model.isYUp).isTrue()
    }

    @Test
    fun `XYZ`() {
        assertThat(parse("0 0 0 255 0 0\n1, 2, 3, 0, 255, 0\n", "xyz").colors!!.map { it.toInt() and 255 }).containsExactly(255, 0, 0, 0, 255, 0).inOrder()
    }

    @Test
    fun `what's wrong with a file is said`() {
        fun problem(text: String, kind: String) = assertThrows(IllegalArgumentException::class.java) { parse(text, kind) }.message
        assertThat(problem("hello", "ply")).contains("header is incomplete")
        assertThat(problem("nothing here", "xyz")).contains("no points")
        assertThat(problem("ply\nformat ascii 1.0\nelement vertex 2\n${plyColors}end_header\n0 0 0 1 2 3\n", "ply")).contains("ends too early")
    }

    @Test
    fun `it's as large as most of it, not as a few points far off`() {
        val positions = FloatArray(3000)
        for (i in 0 until 1000) positions[i * 3] = (i % 100).toFloat()
        positions[0] = 1e6f
        assertThat(Model3dScene(Model3d(positions)).radius).isLessThan(60f)
    }

    @Test
    fun `the middle of the model is in the middle of the screen`() {
        val scene = Model3dScene(Model3d(floatArrayOf(0f, 0f, 0f, 2f, 4f, 6f)))
        val m = scene.view(Model3dCamera(), 100, 50).matrix
        val w = m[3] * 1 + m[7] * 2 + m[11] * 3 + m[15]
        assertThat((m[0] * 1 + m[4] * 2 + m[8] * 3 + m[12]) / w).isWithin(1e-4f).of(0f)
        assertThat((m[1] * 1 + m[5] * 2 + m[9] * 3 + m[13]) / w).isWithin(1e-4f).of(0f)
        assertThat(w).isGreaterThan(0f)
    }
}
