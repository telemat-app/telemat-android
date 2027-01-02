/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * The messenger's own sign-in page in a browser inside the app (Messenger, Instagram): once the user is signed in,
 * the cookies the bridge asked for are there, and are handed to [onCookies] once, without the user copying anything.
 * The browser starts signed out, so a previous account's cookies aren't taken by mistake.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CookieWebView(params: JSONObject, onCookies: (Map<String, String>) -> Unit) {
    val url = params.optString("url")
    val fields = remember(params) { params.optJSONArray("fields").objects() }
    val waitFor = remember(params) { params.optString("wait_for_url_pattern").takeIf { it.isNotEmpty() }?.toRegex() }
    val currentOnCookies by rememberUpdatedState(onCookies)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var submitted by remember { mutableStateOf(false) }

    fun check(view: WebView) {
        if (submitted) return
        val pageUrl = view.url.orEmpty()
        if (waitFor != null && !waitFor.containsMatchIn(pageUrl)) return
        val values = cookieValues(fields, url)
        val missing = fields.filter { it.optBoolean("required") && it.optString("id") !in values }
        if (missing.isEmpty() && values.isNotEmpty()) {
            submitted = true
            currentOnCookies(values)
        }
    }

    AndroidView(
        factory = { context ->
            CookieManager.getInstance().removeAllCookies(null)
            WebView(context).apply {
                // Else the page takes itself to have no height, and what it centres, like the question about cookies, is off.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                params.optString("user_agent").takeIf { it.isNotEmpty() }?.let { settings.userAgentString = it }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String?) = check(view)
                }
                loadUrl(url)
                webView = this
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
    // Some sign-ins finish without loading a page (the site's own script does it): look again now and then.
    LaunchedEffect(webView) {
        val view = webView ?: return@LaunchedEffect
        while (!submitted) {
            delay(2_000)
            check(view)
        }
    }
}

/** The values of the fields the bridge asked for that the browser's cookies have, by field ID. */
private fun cookieValues(fields: List<JSONObject>, pageUrl: String): Map<String, String> {
    val manager = CookieManager.getInstance()
    val pageHost = Uri.parse(pageUrl).host.orEmpty()
    val jars = mutableMapOf<String, Map<String, String>>()
    fun jar(domain: String) = jars.getOrPut(domain) {
        manager.getCookie("https://${domain.trimStart('.')}").orEmpty()
            .split(';')
            .mapNotNull { pair -> pair.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }
            .toMap()
    }
    val result = mutableMapOf<String, String>()
    for (field in fields) {
        val sources = field.optJSONArray("sources").objects()
        for (source in sources) {
            if (source.optString("type") != "cookie") continue
            val domain = source.optString("cookie_domain").ifEmpty { pageHost }
            val value = jar(domain)[source.optString("name")]
            if (!value.isNullOrEmpty()) {
                result[field.optString("id")] = value
                break
            }
        }
    }
    return result
}
