/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.location.api.internal

import io.element.android.features.enterprise.api.remoteconfig.MapTilerConfig

/**
 * Telemat: OpenFreeMap, which needs no API key and no account. Used when no MapTiler key is provided at build time.
 *
 * It only serves map styles and tiles, not static images, so [MapSnapshots] draws those on the device.
 */
internal object OpenFreeMap {
    private const val BASE_URL = "https://tiles.openfreemap.org/styles"

    /** The credits its licence asks for. */
    const val CREDITS = "OpenFreeMap © OpenMapTiles © OpenStreetMap"

    val config = MapTilerConfig(
        apiKey = "",
        lightStyleId = "liberty",
        darkStyleId = "dark",
        baseUrl = BASE_URL,
    )

    fun isUsedBy(mapTilerConfig: MapTilerConfig) = mapTilerConfig.baseUrl == BASE_URL
}
