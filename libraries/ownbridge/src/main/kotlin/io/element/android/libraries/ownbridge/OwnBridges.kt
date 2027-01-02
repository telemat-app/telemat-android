/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.ownbridge

import android.content.Context
import android.os.Build
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

private const val PAUSED = "paused"
private const val MOVED_AWAY = "moved_away"

/** A bridge that runs on this phone: [userId]'s, to the messenger [network]. */
class OwnBridge(val userId: String, val network: String, val dir: File, internal val homeserverUrl: String, internal val token: String) {
    val config get() = File(dir, "config.yaml")

    /** Whether it's only kept for when the user connects the messenger again, to go on with the same chats. */
    val isPaused get() = pause.exists()
    internal val pause get() = File(dir, PAUSED)

    /** Whether it runs on another device by now, which the server lets in instead. */
    val isMovedAway get() = movedAway.exists()
    internal val movedAway get() = File(dir, MOVED_AWAY)
    /** The start of the SHA-256 of its token, by which the server says which device has it. */
    val tokenId: String
        get() = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    internal val backupKey get() = File(dir, "backup.key")
    internal val database get() = File(dir, "bridge.db")
}

/**
 * The bridges that run on this phone instead of on the server, each a program of its own in the app's library folder:
 * the sign-in to the messenger and the chats as they come from it stay in the app's private files, and what goes to the
 * server, for the other devices, is end-to-end encrypted. The server has own_bridges.py and hub.py of telemat-server
 * for them. They run in [OwnBridgeService].
 */
class OwnBridges(context: Context) {
    private val context = context.applicationContext
    private val root = File(this.context.noBackupFilesDir, "own_bridges")

    /** Whether this phone can run a bridge to [network]. */
    fun canRun(network: String): Boolean = Build.VERSION.SDK_INT >= MIN_SDK && program(network).canExecute()

    internal fun program(network: String) = File(context.applicationInfo.nativeLibraryDir, "lib${network}bridge.so")

    fun all(): List<OwnBridge> = root.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { dir ->
        val about = runCatching { JSONObject(File(dir, ABOUT).readText()) }.getOrNull() ?: return@mapNotNull null
        OwnBridge(
            userId = about.optString("user_id"),
            network = about.optString("network"),
            dir = dir,
            homeserverUrl = about.optString("homeserver_url"),
            token = about.optString("as_token"),
        )
    }

    fun find(userId: String, network: String): OwnBridge? =
        all().firstOrNull { it.userId == userId && it.network == network && !it.isMovedAway }

    /**
     * Sets a bridge up, or the one there is that was paused, and starts it.
     *
     * @param registration what the server answers to own_bridges.
     * @param backupKey encrypts its copies on the server; null when the user has no secrets to make one from.
     * @param database what the bridge had on another device, from [openBackup].
     */
    fun add(
        network: String,
        name: String,
        homeserverUrl: String,
        registration: JSONObject,
        backupKey: ByteArray? = null,
        database: ByteArray? = null,
    ) {
        val dir = File(root, registration.getString("id").also { require(SAFE_ID.matches(it)) { "Unexpected bridge ID" } })
        // What it had here before it moved away is older than what it has since.
        if (File(dir, MOVED_AWAY).exists()) dir.deleteRecursively()
        dir.mkdirs()
        database?.let { File(dir, "bridge.db").writeBytes(it) }
        backupKey?.let { File(dir, "backup.key").writeBytes(it) }
        val template = context.assets.open("own_bridge.yaml").bufferedReader().use { it.readText() }
        File(dir, "config.yaml").writeText(ownBridgeConfig(template, name, homeserverUrl, registration, dir, pickleKey(dir)))
        // Last, as a bridge is there once this is.
        val about = JSONObject()
            .put("user_id", registration.getString("user_id"))
            .put("network", network)
            .put("homeserver_url", registration.homeserverUrl(homeserverUrl))
            .put("as_token", registration.getString("as_token"))
        File(dir, ABOUT).writeText(about.toString())
        File(dir, PAUSED).delete()
        OwnBridgeService.start(context, restart = dir.name)
    }

    /** The key of the bridge's own keys in its database, made the first time it's set up. */
    private fun pickleKey(dir: File): String {
        val file = File(dir, "pickle.key")
        if (!file.exists()) {
            // The first version let the bridge make one, which is in its configuration.
            val made = File(dir, "config.yaml").takeIf { it.exists() }?.readText()?.let { PICKLE_KEY.find(it)?.groupValues?.get(1) }
            val random = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            file.writeText(made ?: random)
        }
        return file.readText()
    }

    /** Stops a bridge nobody is signed in on. It keeps what it knows of its chats. */
    fun pause(bridge: OwnBridge) {
        bridge.pause.createNewFile()
        OwnBridgeService.start(context)
    }

    /** What a bridge had on another device; null when the copy isn't of this user's key. */
    fun openBackup(sealed: ByteArray, backupKey: ByteArray): ByteArray? =
        runCatching { OwnBridgeBackup.unseal(sealed, backupKey) }.onFailure { Timber.w(it, "Couldn't open the bridge's backup") }.getOrNull()

    /** Forgets a bridge, with its sign-in to the messenger. The chats it made stay. */
    fun remove(bridge: OwnBridge) {
        File(bridge.dir, ABOUT).delete()
        OwnBridgeService.start(context)
        if (!bridge.dir.deleteRecursively()) Timber.w("Couldn't delete all files of ${bridge.dir.name}")
    }

    companion object {
        /** What the backup's key is derived for, see EncryptionService.deriveKey(). */
        const val BACKUP_PURPOSE = OwnBridgeBackup.PURPOSE

        // What the programs are built for.
        private const val MIN_SDK = Build.VERSION_CODES.P
        private const val ABOUT = "about.json"
        private val PICKLE_KEY = Regex("""^\s+pickle_key: "?(\w{32,})"?\s*$""", RegexOption.MULTILINE)
        private val SAFE_ID = Regex("[a-z0-9_]+")
    }
}

/** The server can have another address for bridges than the apps' [default]. */
private fun JSONObject.homeserverUrl(default: String): String =
    optString("homeserver_url").takeIf { it.startsWith("https://") }.orEmpty().ifEmpty { default }.trimEnd('/')

/** The bridge's configuration: the [template]'s `${NAMES}` filled in. */
internal fun ownBridgeConfig(template: String, name: String, homeserverUrl: String, registration: JSONObject, dir: File, pickleKey: String): String {
    val values = mapOf(
        "HOMESERVER" to registration.homeserverUrl(homeserverUrl),
        "SERVER_NAME" to registration.getString("server_name"),
        "ID" to registration.getString("id"),
        "BOT" to registration.getString("bot"),
        "NAME" to name,
        "AS_TOKEN" to registration.getString("as_token"),
        "HS_TOKEN" to registration.getString("hs_token"),
        "PUPPET_TOKEN" to registration.getString("puppet_token"),
        "PREFIX" to registration.getString("prefix"),
        "USER_ID" to registration.getString("user_id"),
        "DATA" to dir.path,
        "PICKLE_KEY" to pickleKey,
        "NETWORK_CONFIG" to (registration.optJSONObject("network_config") ?: JSONObject()).toString(),
    )
    return Regex("\\$\\{([A-Z_]+)\\}").replace(template) { match ->
        // They're put between quotes in places, or are a word of their own; a line of their own they can't be.
        requireNotNull(values[match.groupValues[1]]) { "Unknown ${match.value}" }.also { require('\n' !in it) { "Unexpected ${match.value}" } }
    }
}
