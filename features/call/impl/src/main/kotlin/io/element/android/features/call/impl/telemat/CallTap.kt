/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.call.impl.telemat

import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.net.toUri
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.element.android.libraries.core.extensions.runCatchingExceptions
import timber.log.Timber

/**
 * Adds call-tap.js (telemat-server web/branding, copied into the assets) to Element Call's page before its own scripts:
 * the bar with the call's transcription, recording and the like, which [CallTools] answers.
 */
internal fun WebView.addCallTap(tools: CallTools) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        Timber.w("This WebView can't run scripts before the page's: no tools in calls")
        return
    }
    val script = runCatchingExceptions { context.assets.open("telemat/call-tap.js").bufferedReader().use { it.readText() } }
        .onFailure { Timber.w(it, "No call-tap.js") }
        .getOrNull() ?: return
    addJavascriptInterface(CallTapBridge(tools), "TelematCallTap")
    WebViewCompat.addDocumentStartJavaScript(this, script, setOf("*"))
}

private class CallTapBridge(private val tools: CallTools) {
    @JavascriptInterface
    fun onSegment(base64: String, start: Double, end: Double) = tools.onSegment(base64, start.toLong(), end.toLong())

    @JavascriptInterface
    fun onMessage(json: String, base64: String) = tools.onMessage(json, base64)
}

/** Tells call-tap.js something: JSON, which is JavaScript too. */
internal fun WebView.postToCallTap(json: String) {
    evaluateJavascript("window.postMessage($json, location.origin)", null)
}

/** Hands call-tap.js a picture of the screen being shared. */
internal fun WebView.postScreenFrame(jpeg: ByteArray) {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)) {
        val page = url?.toUri() ?: return
        WebViewCompat.postWebMessage(this, WebMessageCompat(jpeg), "${page.scheme}://${page.authority}".toUri())
    } else {
        val base64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        evaluateJavascript("window.postMessage(Uint8Array.from(atob('$base64'), (c) => c.charCodeAt(0)).buffer, location.origin)", null)
    }
}
