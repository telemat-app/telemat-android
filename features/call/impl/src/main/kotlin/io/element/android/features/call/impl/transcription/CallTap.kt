/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.transcription

import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import timber.log.Timber

/**
 * Adds call-tap.js (telemat-server web/branding, copied into the assets) to Element Call's page before its own scripts:
 * it listens to the user's own microphone track and hands their utterances to [onAudio]. It stays off until
 * [setCallTranscription] turns it on.
 */
fun WebView.addCallTap(onAudio: (base64: String, start: Long, end: Long) -> Unit) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        Timber.w("This WebView can't run scripts before the page's: no call transcription")
        return
    }
    val script = runCatching { context.assets.open("telemat/call-tap.js").bufferedReader().use { it.readText() } }
        .onFailure { Timber.w(it, "No call-tap.js") }
        .getOrNull() ?: return
    addJavascriptInterface(
        object {
            @JavascriptInterface
            fun onSegment(base64: String, start: Double, end: Double) = onAudio(base64, start.toLong(), end.toLong())
        },
        "TelematCallTap",
    )
    WebViewCompat.addDocumentStartJavaScript(this, script, setOf("*"))
}

/** Tells call-tap.js whether to listen: the user's "Transcribe on Telemat's server" setting. */
fun WebView.setCallTranscription(enabled: Boolean) {
    evaluateJavascript("window.postMessage({telemat: 'call-transcription', enabled: $enabled}, location.origin)", null)
}
