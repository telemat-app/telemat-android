/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.save

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.OutputStream

private const val KBPS_PER_CHANNEL = 96

// What LAME asks for at most, on top of 1.25 bytes a sample.
private const val EXTRA_OUTPUT_BYTES = 7200

/**
 * Writes sound as MP3, which Android has no encoder for. This is LAME, in its Java version; the library's own
 * wrapper uses the desktop's `javax.sound`, so its parts are put together here instead.
 */
internal class Mp3Encoder(
    private val channels: Int,
    sampleRate: Int,
    private val output: OutputStream,
) {
    private val lame = Lame()
    private val flags = run {
        val gainAnalysis = GainAnalysis()
        val bitStream = BitStream()
        val presets = Presets()
        val quantizePvt = QuantizePVT()
        val quantize = Quantize()
        val vbrTag = VBRTag()
        val version = Version()
        val id3Tag = ID3Tag()
        val reservoir = Reservoir()
        val takehiro = Takehiro()
        val mpgLib = MPGLib()
        val decoder = Interface()
        val common = Common()

        lame.setModules(gainAnalysis, bitStream, presets, quantizePvt, quantize, vbrTag, version, id3Tag, mpgLib)
        bitStream.setModules(gainAnalysis, mpgLib, version, vbrTag)
        id3Tag.setModules(bitStream, version)
        presets.setModules(lame)
        quantize.setModules(bitStream, reservoir, quantizePvt, takehiro)
        quantizePvt.setModules(takehiro, reservoir, lame.enc.psy)
        reservoir.setModules(bitStream)
        takehiro.setModules(quantizePvt)
        vbrTag.setModules(lame, bitStream, version)
        mpgLib.setModules(decoder, common)
        decoder.setModules(vbrTag, common)

        lame.lame_init().apply {
            num_channels = channels
            in_samplerate = sampleRate
            out_samplerate = sampleRate
            mode = if (channels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
            brate = KBPS_PER_CHANNEL * channels
            quality = 5
            // They'd have to be filled in at the start of the file afterwards.
            bWriteVbrTag = false
            write_id3tag_automatic = false
            id3Tag.id3tag_init(this)
            val result = lame.lame_init_params(this)
            require(result >= 0) { "Unsupported sound: $channels channel(s) at $sampleRate Hz" }
        }
    }

    /** Encodes [frames] frames of [samples], which has the channels' samples in turns. */
    fun write(samples: ShortArray, frames: Int) {
        // The encoder's integers use their whole range.
        val left = IntArray(frames) { samples[it * channels].toInt() shl 16 }
        val right = if (channels == 1) left else IntArray(frames) { samples[it * channels + 1].toInt() shl 16 }
        val buffer = ByteArray(frames * 5 / 4 + EXTRA_OUTPUT_BYTES)
        val size = lame.lame_encode_buffer_int(flags, left, right, frames, buffer, 0, buffer.size)
        check(size >= 0) { "MP3 encoding failed: $size" }
        output.write(buffer, 0, size)
    }

    /** Writes what's left. Nothing can be written after it. */
    fun finish() {
        val buffer = ByteArray(EXTRA_OUTPUT_BYTES)
        val size = lame.lame_encode_flush(flags, buffer, 0, buffer.size)
        check(size >= 0) { "MP3 encoding failed: $size" }
        output.write(buffer, 0, size)
        lame.lame_close(flags)
    }
}
