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

private const val PAUSED = "paused"

/** A bridge that runs on this phone: [userId]'s, to the messenger [network]. */
data class OwnBridge(val userId: String, val network: String, val dir: File) {
    val config get() = File(dir, "config.yaml")

    /** Whether it's only kept for when the user connects the messenger again, to go on with the same chats. */
    val isPaused get() = pause.exists()
    internal val pause get() = File(dir, PAUSED)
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
        OwnBridge(userId = about.optString("user_id"), network = about.optString("network"), dir = dir)
    }

    fun find(userId: String, network: String): OwnBridge? = all().firstOrNull { it.userId == userId && it.network == network }

    /**
     * Sets a bridge up, or the one there is that was paused, and starts it.
     *
     * @param registration what the server answers to own_bridges.
     */
    fun add(network: String, name: String, homeserverUrl: String, registration: JSONObject) {
        val dir = File(root, registration.getString("id").also { require(SAFE_ID.matches(it)) { "Unexpected bridge ID" } })
        dir.mkdirs()
        val template = context.assets.open("own_bridge.yaml").bufferedReader().use { it.readText() }
        File(dir, "config.yaml").writeText(ownBridgeConfig(template, name, homeserverUrl, registration, dir))
        // Last, as a bridge is there once this is.
        File(dir, ABOUT).writeText(JSONObject().put("user_id", registration.getString("user_id")).put("network", network).toString())
        File(dir, PAUSED).delete()
        OwnBridgeService.start(context)
    }

    /** Stops a bridge nobody is signed in on. It keeps what it knows of its chats. */
    fun pause(bridge: OwnBridge) {
        bridge.pause.createNewFile()
        OwnBridgeService.start(context)
    }

    /** Forgets a bridge, with its sign-in to the messenger. The chats it made stay. */
    fun remove(bridge: OwnBridge) {
        File(bridge.dir, ABOUT).delete()
        OwnBridgeService.start(context)
        if (!bridge.dir.deleteRecursively()) Timber.w("Couldn't delete all files of ${bridge.dir.name}")
    }

    private companion object {
        // What the programs are built for.
        const val MIN_SDK = Build.VERSION_CODES.P
        const val ABOUT = "about.json"
        val SAFE_ID = Regex("[a-z0-9_]+")
    }
}

/** The bridge's configuration: the [template]'s `${NAMES}` filled in. */
internal fun ownBridgeConfig(template: String, name: String, homeserverUrl: String, registration: JSONObject, dir: File): String {
    val values = mapOf(
        // The server can have another address for bridges.
        "HOMESERVER" to registration.optString("homeserver_url").takeIf { it.startsWith("https://") }.orEmpty().ifEmpty { homeserverUrl }.trimEnd('/'),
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
        "NETWORK_CONFIG" to (registration.optJSONObject("network_config") ?: JSONObject()).toString(),
    )
    return Regex("\\$\\{([A-Z_]+)\\}").replace(template) { match ->
        // They're put between quotes in places, or are a word of their own; a line of their own they can't be.
        requireNotNull(values[match.groupValues[1]]) { "Unknown ${match.value}" }.also { require('\n' !in it) { "Unexpected ${match.value}" } }
    }
}
