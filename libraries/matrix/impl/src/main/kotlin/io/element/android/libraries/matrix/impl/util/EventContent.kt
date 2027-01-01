/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.util

import io.element.android.libraries.matrix.api.media.MediaSource
import org.json.JSONObject

/** The file of a message's content, or of its info: at [urlKey], or where it's encrypted, at [fileKey]. */
internal fun JSONObject.source(urlKey: String, fileKey: String): MediaSource? {
    val file = optJSONObject(fileKey)
    return if (file != null) {
        MediaSource(file.optString("url"), JSONObject().put("file", file).toString())
    } else {
        (opt(urlKey) as? String)?.takeIf { it.isNotEmpty() }?.let { MediaSource(it) }
    }
}
