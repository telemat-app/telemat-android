/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package config

object BuildTimeConfig {
    const val APPLICATION_ID = "app.telemat.android"
    const val APPLICATION_NAME = "Telemat"
    // The sign-in page opens the app by it: with Element's, a phone with both apps asked which one to open.
    val METADATA_HOST_REVERSED: String? = "app.telemat"
    val OAUTH_CLIENT_URL_PATH: String? = null
    val URL_WEBSITE: String? = "https://telemat.app"
    val URL_LOGO: String? = "https://telemat.app/vector-icons/app-round-512.png"
    val URL_COPYRIGHT: String? = null
    val URL_ACCEPTABLE_USE: String? = "https://telemat.app/terms.html"
    val URL_PRIVACY: String? = "https://telemat.app/privacy.html"
    val URL_POLICY: String? = "https://telemat.app/privacy.html"
    val SERVICES_MAPTILER_BASE_URL: String? = null
    val SERVICES_MAPTILER_APIKEY: String? = null
    val SERVICES_MAPTILER_LIGHT_MAPID: String? = null
    val SERVICES_MAPTILER_DARK_MAPID: String? = null
    val SERVICES_POSTHOG_HOST: String? = null
    val SERVICES_POSTHOG_APIKEY: String? = null
    val SERVICES_SENTRY_DSN: String? = null
    val SERVICES_SENTRY_DSN_RUST: String? = null
    // seva-pc's rageshake server, reached through Synapse (stt_proxy module); see ~/matrix-work/rageshake.
    val BUG_REPORT_URL: String? = "https://matrix.sevahul.com/_synapse/client/rageshake/submit"
    val BUG_REPORT_APP_NAME: String? = "element-x-seva"
    const val PUSH_CONFIG_INCLUDE_FIREBASE: Boolean = true
    const val PUSH_CONFIG_INCLUDE_UNIFIED_PUSH: Boolean = true
    val PUSHER_APP_ID_RELEASE: String? = null
    val PUSHER_APP_ID_DEBUG: String? = null
    val PUSHER_APP_ID_NIGHTLY: String? = null
    const val ELEMENT_LINKS_ENABLED: Boolean = true
    const val ELEMENT_MOBILE_LINK_PATH: String = "/element/"
    const val MATRIX_SCHEME_LINKS_ENABLED: Boolean = false
}
