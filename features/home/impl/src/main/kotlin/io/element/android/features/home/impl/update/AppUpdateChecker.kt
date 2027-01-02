/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.update

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import kotlin.time.Duration.Companion.hours

/** A release of the app on GitHub, as built by seva-pc's release script. */
data class AppRelease(
    val tag: String,
    val notes: String,
    val url: String,
    // The full hash of the commit the release was built from.
    val commit: String,
    // The file for this phone's processor.
    val apkUrl: String? = null,
)

/**
 * @param available a newer release than the installed one, to offer like Telegram's "Update Telegram" button.
 * @param whatsNew the installed release, while its notes haven't been shown since it was installed.
 */
data class AppUpdates(
    val available: AppRelease? = null,
    val whatsNew: AppRelease? = null,
)

/**
 * Checks the GitHub releases Obtainium installs this build from, so it's clear when an update is out
 * and what changed once it's installed. Only for the Obtainium build: store builds update through the store.
 */
@SingleIn(AppScope::class)
@Inject
class AppUpdateChecker(
    private val okHttpClient: OkHttpClient,
    private val buildMeta: BuildMeta,
    private val dispatchers: CoroutineDispatchers,
    @ApplicationContext context: Context,
) {
    private val prefs = context.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private val updates = MutableStateFlow(AppUpdates())
    val updatesFlow: StateFlow<AppUpdates> = updates.asStateFlow()
    private var lastCheck = 0L

    suspend fun check() {
        if (!buildMeta.applicationId.endsWith(".nightly")) return
        if (System.currentTimeMillis() - lastCheck < 1.hours.inWholeMilliseconds) return
        lastCheck = System.currentTimeMillis()
        val releases = runCatching { fetchReleases() }
            .onFailure { Timber.w(it, "Failed to check for app updates") }
            .getOrNull() ?: return
        val installedIndex = releases.indexOfFirst { it.isBuildOf(buildMeta.gitRevision) }
        // Releases are newest first: an update is anything newer than the installed one.
        val available = releases.firstOrNull()?.takeIf { installedIndex != 0 }
        val installed = releases.getOrNull(installedIndex)
        val whatsNew = installed?.takeIf { prefs.getString(KEY_SEEN_REVISION, null) != buildMeta.gitRevision }
        updates.update { AppUpdates(available = available, whatsNew = whatsNew) }
    }

    fun dismissWhatsNew() {
        prefs.edit { putString(KEY_SEEN_REVISION, buildMeta.gitRevision) }
        updates.update { it.copy(whatsNew = null) }
    }

    private suspend fun fetchReleases(): List<AppRelease> = withContext(dispatchers.io) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/$RELEASES_REPO/releases?per_page=20")
            .header("Accept", "application/vnd.github+json")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val json = JSONArray(response.body.string())
            (0 until json.length()).map { json.getJSONObject(it) }
                .filterNot { it.optBoolean("draft") || it.optBoolean("prerelease") }
                // GitHub doesn't list releases by publication date: newest first, as the update check expects.
                .sortedByDescending { it.optString("published_at") }
                .map {
                    AppRelease(
                        tag = it.getString("tag_name"),
                        notes = it.optString("body"),
                        url = it.getString("html_url"),
                        commit = it.optString("target_commitish"),
                        apkUrl = it.apkUrl(),
                    )
                }
        }
    }

    private fun JSONObject.apkUrl(): String? {
        val assets = optJSONArray("assets") ?: return null
        val urls = (0 until assets.length()).map { assets.getJSONObject(it) }
            .associate { it.optString("name") to it.optString("browser_download_url") }
        return urls["telemat-arm64.apk"].takeIf { "arm64-v8a" in Build.SUPPORTED_ABIS } ?: urls["telemat-universal.apk"]
    }

    // Releases are created with the full commit hash as their target; the app knows its short hash.
    private fun AppRelease.isBuildOf(revision: String): Boolean {
        return revision.length >= 7 && commit.startsWith(revision)
    }

    private companion object {
        const val RELEASES_REPO = "telemat-app/telemat-android"
        const val KEY_SEEN_REVISION = "seen_revision"
    }
}
