/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.ownbridge

import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.push.api.notifications.ForegroundServiceType
import io.element.android.libraries.push.api.notifications.NotificationIdProvider
import io.element.android.libraries.sessionstorage.api.SessionStore
import io.element.android.libraries.sessionstorage.api.observer.SessionListener
import io.element.android.libraries.sessionstorage.api.observer.SessionObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Keeps the [OwnBridges] running: one that ends is started again, after a while that grows when it keeps ending. */
class OwnBridgeService : Service() {
    @Inject lateinit var sessionStore: SessionStore
    @Inject lateinit var sessionObserver: SessionObserver

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val running = mutableMapOf<String, Job>()
    private val bridges by lazy { OwnBridges(this) }

    // Who signs out of Telemat takes their bridges along.
    private val sessionListener = object : SessionListener {
        override suspend fun onSessionDeleted(userId: String, wasLastSession: Boolean) {
            bridges.all().filter { it.userId == userId }.forEach(bridges::remove)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("InlinedApi")
    override fun onCreate() {
        super.onCreate()
        bindings<OwnBridgeBindings>().inject(this)
        sessionObserver.addListener(sessionListener)
        runCatchingExceptions {
            ServiceCompat.startForeground(
                this,
                NotificationIdProvider.getForegroundServiceNotificationId(ForegroundServiceType.OWN_BRIDGE),
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING,
            )
        }.onFailure {
            Timber.e(it, "Couldn't keep the bridges running")
            stopSelf()
        }
        scope.launch {
            // Those of accounts that were signed out of while this wasn't running.
            val accounts = sessionStore.getAllSessions().map { it.userId }.toSet()
            bridges.all().filter { it.userId !in accounts }.forEach(bridges::remove)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // One that was set up anew doesn't wait for the time the one before would be tried again.
        intent?.getStringExtra(EXTRA_RESTART)?.let { running.remove(it)?.cancel() }
        val there = bridges.all().filter { it.isToRun }.associateBy { it.dir.name }
        running.keys.filter { it !in there }.forEach { running.remove(it)?.cancel() }
        there.forEach { (name, bridge) ->
            running.getOrPut(name) { scope.launch { keepRunning(bridge) } }
        }
        if (there.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        sessionObserver.removeListener(sessionListener)
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun keepRunning(bridge: OwnBridge) {
        var wait = FIRST_WAIT
        while (scope.isActive) {
            val start = TimeSource.Monotonic.markNow()
            val result = runCatchingExceptions { run(bridge) }
            Timber.w("The bridge to ${bridge.network} ended: ${result.getOrNull() ?: result.exceptionOrNull()}")
            if (result.getOrNull() == EXIT_NOT_LET_IN) {
                // Its tokens were replaced: another device of the user's has taken it over.
                bridge.movedAway.createNewFile()
                OwnBridgeService.start(this)
                return
            }
            wait = nextWait(wait, ranFor = start.elapsedNow())
            delay(wait)
        }
    }

    private suspend fun keepBackedUp(bridge: OwnBridge) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        // First once the newest chats are in.
        delay(FIRST_BACKUP)
        while (true) {
            runCatchingExceptions { backUp(bridge) }.onFailure { Timber.w(it, "Couldn't back up the bridge to ${bridge.network}") }
            delay(BACKUP_INTERVAL)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun backUp(bridge: OwnBridge) = withContext(Dispatchers.IO) {
        val key = bridge.backupKey.takeIf { it.exists() }?.readBytes() ?: return@withContext
        val copy = File(cacheDir, "${bridge.dir.name}.db")
        try {
            OwnBridgeBackup.copyDatabase(from = bridge.database, to = copy)
            OwnBridgeBackup.upload(bridge.homeserverUrl, bridge.token, OwnBridgeBackup.seal(copy.readBytes(), key))
        } finally {
            copy.delete()
        }
    }

    /** Runs a bridge until it ends, or until this is cancelled, which ends it. Returns its exit code. */
    private suspend fun run(bridge: OwnBridge): Int {
        val log = File(bridge.dir, "log.txt")
        if (log.length() > MAX_LOG_BYTES) log.renameTo(File(bridge.dir, "log.old.txt"))
        val process = ProcessBuilder(bridges.program(bridge.network).path, "-c", bridge.config.path)
            .directory(bridge.dir)
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .apply {
                environment()["HOME"] = bridge.dir.path
                environment()["TMPDIR"] = cacheDir.path
            }
            .start()
        return try {
            coroutineScope {
                // Only of one that runs well: a fault isn't to take the place of what was there before.
                val backups = launch { keepBackedUp(bridge) }
                runInterruptible(Dispatchers.IO) { process.waitFor() }.also { backups.cancel() }
            }
        } finally {
            // Asks it to end, like SIGTERM does on a server: it saves what it has.
            process.destroy()
        }
    }

    private fun createNotification(): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_MIN)
                .setName("Messengers connected on this phone")
                .setShowBadge(false)
                .build()
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntentCompat.getActivity(this, 0, it, 0, false) }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(CommonDrawables.ic_notification)
            .setContentTitle("Your messengers are connected on this phone")
            .setContentText("Telemat passes their chats on to your other devices, encrypted")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "OWN_BRIDGES"
        // How a bridge ends when the server doesn't know its token.
        private const val EXIT_NOT_LET_IN = 16
        private val FIRST_BACKUP = 10.minutes
        private val BACKUP_INTERVAL = 6.hours
        private const val MAX_LOG_BYTES = 1_000_000L

        private const val EXTRA_RESTART = "restart"

        /** @param restart the directory's name of a bridge to start from the beginning. */
        fun start(context: Context, restart: String? = null) {
            val intent = Intent(context, OwnBridgeService::class.java).putExtra(EXTRA_RESTART, restart)
            runCatchingExceptions { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Timber.w(it, "Couldn't start the bridges") }
        }
    }
}

private val OwnBridge.isToRun get() = !isPaused && !isMovedAway

private val FIRST_WAIT = 2.seconds
private val LONGEST_WAIT = 10.minutes

/** How long to wait before a bridge that ended is started again, when it was waited [last] for it the time before. */
internal fun nextWait(last: Duration, ranFor: Duration): Duration =
    if (ranFor > LONGEST_WAIT) FIRST_WAIT else (last * 2).coerceAtMost(LONGEST_WAIT)

/** Starts the bridges when the phone starts, and after an update of the app. */
class OwnBridgeStarter : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (OwnBridges(context).all().any { it.isToRun }) OwnBridgeService.start(context)
    }
}

@ContributesTo(AppScope::class)
interface OwnBridgeBindings {
    fun inject(service: OwnBridgeService)
}
