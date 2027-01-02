/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.model3d

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options

/**
 * Lets the app's image loader make the picture of a point cloud or 3D model, for a chat, and keep it like those of
 * photos. The file's kind comes as its MIME type, [mimeTypeOf], as its content doesn't tell for all of them.
 */
class Model3dDecoder private constructor(private val source: ImageSource, private val kind: String) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bytes = source.source().use { it.readByteArray() }
        val bitmap = Model3dScene(Model3dParser.parse(bytes, kind)).toBitmap(WIDTH, HEIGHT)
        return DecodeResult(image = bitmap.asImage(), isSampled = false)
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? =
            result.mimeType?.takeIf { it.startsWith(PREFIX) }?.let { Model3dDecoder(result.source, it.removePrefix(PREFIX)) }
    }

    companion object {
        private const val PREFIX = "model/telemat-"
        const val WIDTH = 800
        const val HEIGHT = 500

        fun mimeTypeOf(fileName: String): String? = Model3dParser.kindOf(fileName)?.let { PREFIX + it }
    }
}
