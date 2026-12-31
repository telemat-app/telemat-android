/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import java.io.File
import java.nio.ByteBuffer

private val INFO_ID = byteArrayOf(0x15, 0x49, 0xa9.toByte(), 0x66)
private val DURATION_ID = byteArrayOf(0x44, 0x89.toByte())

// The header is within this.
private const val HEAD_BYTES = 1024

/**
 * WebView leaves the length out of the WebM files it records, as it writes them while recording; players then show
 * none, and can't be moved along. Puts it in, or leaves the file as it was when it isn't as expected.
 */
internal fun writeWebmDuration(file: File, durationMs: Long) {
    val head = file.inputStream().use { it.readNBytesCompat(HEAD_BYTES) }
    val patched = patchWebmHead(head, durationMs) ?: return
    val result = File(file.parentFile, "${file.name}.tmp")
    result.outputStream().use { output ->
        output.write(patched)
        file.inputStream().use { input ->
            input.skip(head.size.toLong())
            input.copyTo(output)
        }
    }
    check(result.renameTo(file)) { "Couldn't replace the recording" }
}

private fun java.io.InputStream.readNBytesCompat(count: Int): ByteArray {
    val buffer = ByteArray(count)
    var size = 0
    while (size < count) {
        val read = read(buffer, size, count - size)
        if (read < 0) break
        size += read
    }
    return buffer.copyOf(size)
}

/** The beginning of the file with the length in it. */
internal fun patchWebmHead(head: ByteArray, durationMs: Long): ByteArray? {
    val info = head.indexOf(INFO_ID, 0, head.size)
    if (info < 0) return null
    // The size of the Info element: as many bytes as the first one has zero bits in front, and one more.
    val at = info + INFO_ID.size
    if (at >= head.size) return null
    val first = head[at].toInt() and 0xff
    val length = Integer.numberOfLeadingZeros(first) - 23
    if (length > 8 || at + length > head.size) return null
    var size = (first and (0xff shr length)).toLong()
    for (i in 1 until length) size = size * 256 + (head[at + i].toInt() and 0xff)
    val start = at + length
    if (size > head.size - start) return null
    val end = start + size.toInt()
    if (head.indexOf(DURATION_ID, start, end) >= 0) return null
    // In units of the file's timestamp scale, which browsers leave at a millisecond.
    val duration = ByteBuffer.allocate(11).put(DURATION_ID).put(0x88.toByte()).putDouble(durationMs.toDouble()).array()
    var left = size + duration.size
    if (left >= (1L shl (7 * length)) - 1) return null
    val result = head.copyOfRange(0, end) + duration + head.copyOfRange(end, head.size)
    for (i in length - 1 downTo 0) {
        result[at + i] = (left and 0xff).toByte()
        left = left shr 8
    }
    result[at] = (result[at].toInt() or (0x80 shr (length - 1))).toByte()
    return result
}

private fun ByteArray.indexOf(wanted: ByteArray, from: Int, to: Int): Int =
    (from..to - wanted.size).firstOrNull { i -> wanted.indices.all { this[i + it] == wanted[it] } } ?: -1
