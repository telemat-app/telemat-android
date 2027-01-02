/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.CacheDirectory
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.di.annotations.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File

sealed interface AppInstall {
    data object Idle : AppInstall

    /** @param percent how much of the update is there. */
    data class Downloading(val percent: Int) : AppInstall

    /** Telemat closes as it's replaced. */
    data object Installing : AppInstall

    data object Failed : AppInstall
}

/**
 * Updates the app from within it: downloads the release and hands it to Android, which checks that it's signed by the
 * same key as the installed one. Once Telemat may install apps, which Android asks for the first time, there's nothing
 * more to confirm.
 */
@SingleIn(AppScope::class)
@Inject
class AppInstaller(
    private val okHttpClient: OkHttpClient,
    private val dispatchers: CoroutineDispatchers,
    @ApplicationContext private val context: Context,
    @CacheDirectory private val cacheDirectory: File,
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AppInstall>(AppInstall.Idle)
    val state: StateFlow<AppInstall> = _state

    fun install(release: AppRelease) {
        val url = release.apkUrl ?: return
        if (_state.value is AppInstall.Downloading || _state.value is AppInstall.Installing) return
        if (!context.packageManager.canRequestPackageInstalls()) {
            // Back from there, the button does the rest.
            val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
            context.startActivity(settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        _state.value = AppInstall.Downloading(0)
        appCoroutineScope.launch {
            runCatchingExceptions {
                val apk = withContext(dispatchers.io) { download(url, File(cacheDirectory, "update/${release.tag}.apk")) }
                _state.value = AppInstall.Installing
                withContext(dispatchers.io) { commit(apk) }
            }.onFailure {
                Timber.w(it, "Couldn't update the app")
                _state.value = AppInstall.Failed
            }
        }
    }

    private fun download(url: String, apk: File): File {
        apk.parentFile?.listFiles()?.filter { it != apk }?.forEach { it.safeDelete() }
        apk.parentFile?.mkdirs()
        okHttpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val size = response.body.contentLength()
            if (size > 0 && apk.length() == size) return apk
            apk.outputStream().use { output ->
                val input = response.body.byteStream()
                val buffer = ByteArray(BUFFER_SIZE)
                var done = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (size > 0) _state.value = AppInstall.Downloading((done * 100 / size).toInt())
                }
                check(size <= 0 || done == size) { "Only $done of $size bytes came" }
            }
        }
        return apk
    }

    private fun commit(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("telemat.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output) }
                session.fsync(output)
            }
            session.commit(resultIntent(sessionId).intentSender)
        }
    }

    private fun resultIntent(sessionId: Int): PendingIntent {
        val action = "${context.packageName}.UPDATE_RESULT"
        ContextCompat.registerReceiver(context, InstallResult(), IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        // The system fills in how it went.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getBroadcast(context, sessionId, Intent(action).setPackage(context.packageName), flags)
    }

    private inner class InstallResult : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    // Another answer comes once it's confirmed or not.
                    return
                }
                PackageInstaller.STATUS_SUCCESS,
                PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = AppInstall.Idle
                else -> {
                    Timber.w("Couldn't update the app: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    _state.value = AppInstall.Failed
                }
            }
            context.unregisterReceiver(this)
        }
    }

    private companion object {
        const val BUFFER_SIZE = 256 * 1024
    }
}
