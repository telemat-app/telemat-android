/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.save

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.OutputStream
import java.nio.ByteOrder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val DEQUEUE_TIMEOUT_US = 10_000L

/** Writes the sound of [source], in any format the device can play, to [output] as MP3, piece by piece. */
internal suspend fun convertToMp3(source: File, output: OutputStream) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(source.path)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
        } ?: error("No sound in the file")
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        codec.configure(format, null, null, 0)
        codec.start()
        codec.decodeTo(extractor, output)
    } finally {
        codec?.release()
        extractor.release()
    }
}

private suspend fun MediaCodec.decodeTo(extractor: MediaExtractor, output: OutputStream) {
    val info = MediaCodec.BufferInfo()
    var encoder: Mp3Encoder? = null
    var channels = 0
    var inputEnded = false
    while (true) {
        currentCoroutineContext().ensureActive()
        if (!inputEnded) {
            val index = dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
            if (index >= 0) {
                val size = extractor.readSampleData(checkNotNull(getInputBuffer(index)), 0)
                if (size < 0) {
                    queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputEnded = true
                } else {
                    queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                    extractor.advance()
                }
            }
        }
        val index = dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US)
        if (index < 0) continue
        if (info.size > 0) {
            val mp3 = encoder ?: run {
                // Known for sure only now: the file's own format may differ from what is decoded.
                val decoded = outputFormat
                val encoding = if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    decoded.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
                check(encoding == AudioFormat.ENCODING_PCM_16BIT) { "Unsupported sound encoding: $encoding" }
                channels = decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                check(channels in 1..2) { "Unsupported number of channels: $channels" }
                Mp3Encoder(channels, decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE), output).also { encoder = it }
            }
            val buffer = checkNotNull(getOutputBuffer(index))
            buffer.position(info.offset).limit(info.offset + info.size)
            val samples = ShortArray(info.size / Short.SIZE_BYTES)
            buffer.slice().order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)
            mp3.write(samples, samples.size / channels)
        }
        releaseOutputBuffer(index, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
    }
    checkNotNull(encoder) { "No sound in the file" }.finish()
}
