/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.accounts

import android.util.Base64
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.telemat.NETWORKS
import io.element.android.libraries.matrix.api.telemat.ownBridge
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * What the Accounts screen needs to reach the bridges: the homeserver and the user's token.
 *
 * @param encryption for the key of the backup of a bridge on this phone; only needed to set one up.
 */
data class BridgeAccess(
    val homeserverUrl: String,
    val sessionId: SessionId,
    val tokens: HomeserverTokens,
    val encryption: EncryptionService? = null,
)

/**
 * @param tokenIds for each of [registered], what tells whether this device has it, see OwnBridge.tokenId.
 * @param backedUp those of [registered] whose chats the next device can go on with.
 */
data class OwnBridgeNetworks(
    val registered: List<String> = emptyList(),
    val possible: List<String> = emptyList(),
    val backedUp: List<String> = emptyList(),
    val tokenIds: Map<String, String> = emptyMap(),
)

enum class Backfill { More, Done, Unsupported }

/**
 * Someone on a messenger the user can write to, as the bridge knows them.
 *
 * @param identifiers how they're reached on the messenger, e.g. their phone number or @username.
 * @param dmRoomId the chat with them, when there's one already.
 */
data class BridgeContact(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val identifiers: List<String>,
    val dmRoomId: String?,
)

/**
 * What a messenger asks of a new group: how many people besides the user, and whether it takes a name.
 *
 * @param type the kind of group, as the bridge names it, e.g. "group".
 */
data class BridgeGroupType(
    val type: String,
    val minPeople: Int,
    val maxPeople: Int?,
    val takesName: Boolean,
    val needsName: Boolean,
    val nameMaxLength: Int?,
)

data class BridgeLoginFlow(val id: String, val name: String, val description: String)

/**
 * @param spaceRoom the account's personal space, which holds its chats.
 * @param handle how the account is told apart from another one on the same messenger: its @username, else its phone.
 * @param avatar the mxc address of its photo.
 * @param phone its number, with the country code.
 * @param bridge the bridge it's on, as the other calls of [BridgeApi] take it.
 */
data class BridgeLogin(
    val id: String,
    val name: String,
    val state: String?,
    val spaceRoom: String? = null,
    val handle: String? = null,
    val avatar: String? = null,
    val bridge: String = "",
    val phone: String? = null,
)

/**
 * A step of a bridge's login, as the bridge describes it (bridgev2 provisioning v3): a form, cookies from a website,
 * something to show while waiting for the phone, or done.
 */
class BridgeLoginStep(val json: JSONObject) {
    val loginId: String = json.optString("login_id")
    val type: String = json.optString("type")
    val stepId: String = json.optString("step_id")
    val instructions: String = json.opt("instructions").asText()
    val inputFields: List<JSONObject> = json.optJSONObject("user_input")?.optJSONArray("fields").objects()
    val cookies: JSONObject? = json.optJSONObject("cookies")
    val display: JSONObject? = json.optJSONObject("display_and_wait")
}

/**
 * The bridges' login API, reached through the homeserver's bridge_login module (telemat-server), with the user's
 * own token, which the bridges check with the homeserver.
 */
class BridgeApi(private val access: BridgeAccess) {
    // A step shown while waiting for the phone holds the request until something happens there.
    private val client = OkHttpClient.Builder().readTimeout(5, TimeUnit.MINUTES).build()

    suspend fun serverInfo(): ServerInfo {
        val (_, json) = requestUrl("/_synapse/client/telemat/bridges", null)
        val server = json.optJSONObject("server")
        return ServerInfo(
            owner = server?.optString("owner")?.takeIf { it.isNotEmpty() },
            privacyUrl = server?.optString("privacy")?.takeIf { it.startsWith("https://") },
        )
    }

    /** The server's bridges and the user's own, on a device of theirs: each with its messenger's name. */
    suspend fun bridges(): List<Pair<String, String>> {
        val own = runCatching { ownBridges().registered }.getOrDefault(emptyList())
        return NETWORKS.flatMap { (network, name) -> listOfNotNull(network to name, (ownBridge(network) to name).takeIf { network in own }) }
    }

    /** Which messengers the user has connected on a device of theirs, and which the server lets them. */
    suspend fun ownBridges(): OwnBridgeNetworks {
        val (code, json) = requestUrl("/_synapse/client/telemat/own_bridges", null)
        if (code !in 200..299) return OwnBridgeNetworks()
        val bridges = json.optJSONArray("bridges").objects()
        return OwnBridgeNetworks(
            registered = bridges.map { it.optString("network") },
            tokenIds = bridges.associate { it.optString("network") to it.optString("token_id") },
            backedUp = bridges.filter { it.optLong("backup") > 0 }.map { it.optString("network") },
            possible = json.optJSONArray("networks")?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty(),
        )
    }

    /**
     * Gives the user a bridge for a device of theirs, or the one they have: what its configuration needs.
     *
     * @param isNew a new one in any case; the one there was, on another device, is no more.
     * @param isMoving the same one, for this device instead of the one that had it.
     */
    suspend fun registerOwnBridge(network: String, isNew: Boolean, isMoving: Boolean): JSONObject {
        val body = JSONObject().put("network", network).put("reset", isNew).put("move", isMoving)
        val (code, json) = requestUrl("/_synapse/client/telemat/own_bridges", body)
        if (code !in 200..299) error(json.optString("error").ifEmpty { "The server answered $code" })
        return json
    }

    /** What the user's bridge had on another device, encrypted; null when there's no such backup. */
    suspend fun ownBridgeBackup(network: String): ByteArray? {
        val (code, json) = requestUrl("/_synapse/client/telemat/own_bridges_backup?network=${network.encoded()}", null)
        if (code == 404) return null
        check(code in 200..299) { json.optString("error").ifEmpty { "The server answered $code" } }
        return Base64.decode(json.getString("backup"), Base64.DEFAULT)
    }

    /** The server's bridges, by name; null from a server that doesn't say. */
    suspend fun serverBridges(): List<String>? {
        val (code, json) = requestUrl("/_synapse/client/telemat/bridges", null)
        val bridges = json.optJSONArray("bridges")?.takeIf { code in 200..299 } ?: return null
        return (0 until bridges.length()).map { bridges.optString(it) }
    }

    suspend fun logins(bridge: String): List<BridgeLogin> =
        call(bridge, "/v3/whoami").optJSONArray("logins").objects().map { login ->
            val profile = login.optJSONObject("profile")
            BridgeLogin(
                id = login.optString("id"),
                name = login.optString("name").ifEmpty { login.optString("id") },
                state = login.optJSONObject("state")?.optString("state_event")?.takeIf { it.isNotEmpty() },
                spaceRoom = login.optString("space_room").takeIf { it.isNotEmpty() },
                handle = profile?.optString("username")?.takeIf { it.isNotEmpty() }?.let { "@$it" }
                    ?: profile?.optString("phone")?.takeIf { it.isNotEmpty() },
                avatar = profile?.optString("avatar")?.takeIf { it.startsWith("mxc://") },
                bridge = bridge,
                phone = profile?.optString("phone")?.takeIf { it.isNotEmpty() },
            )
        }

    suspend fun flows(bridge: String): List<BridgeLoginFlow> =
        call(bridge, "/v3/login/flows").optJSONArray("flows").objects().map { flow ->
            BridgeLoginFlow(flow.optString("id"), flow.opt("name").asText(), flow.opt("description").asText())
        }

    suspend fun start(bridge: String, flowId: String) = BridgeLoginStep(call(bridge, "/v3/login/start/${flowId.encoded()}", JSONObject()))

    /** Answers a step: a form's fields or the cookies, or nothing to wait on a step shown on screen. */
    suspend fun submit(bridge: String, step: BridgeLoginStep, fields: Map<String, String> = emptyMap()) = BridgeLoginStep(
        call(bridge, "/v3/login/step/${step.loginId.encoded()}/${step.stepId.encoded()}/${step.type}", JSONObject(fields))
    )

    suspend fun cancel(bridge: String, step: BridgeLoginStep) {
        runCatching { call(bridge, "/v3/login/cancel/${step.loginId.encoded()}", JSONObject()) }
    }

    suspend fun logout(bridge: String, loginId: String) {
        call(bridge, "/v3/logout/${loginId.encoded()}", JSONObject())
    }

    /** The user's contacts on a messenger, for the bridges that can list them. */
    suspend fun contacts(bridge: String): List<BridgeContact> = call(bridge, "/v3/contacts").optJSONArray("contacts").contacts()

    /** People on a messenger matching a name or username, for the bridges that can search. */
    suspend fun searchUsers(bridge: String, query: String): List<BridgeContact> =
        call(bridge, "/v3/search_users", JSONObject().put("query", query)).optJSONArray("results").contacts()

    /** Starts a chat on a messenger with someone, by phone number or username: the room of the chat. */
    suspend fun createDm(bridge: String, identifier: String): String? =
        call(bridge, "/v3/create_dm/${identifier.trim().encoded()}", JSONObject()).optString("dm_room_mxid").takeIf { it.isNotEmpty() }

    /** The kind of group a messenger can create, or null for a bridge that can't. */
    suspend fun groupType(bridge: String): BridgeGroupType? {
        val types = call(bridge, "/v3/capabilities").optJSONObject("group_creation") ?: return null
        val type = types.keys().asSequence().firstOrNull() ?: return null
        val spec = types.getJSONObject(type)
        val name = spec.optJSONObject("name")
        val participants = spec.optJSONObject("participants")
        return BridgeGroupType(
            type = type,
            minPeople = participants?.optInt("min_length", 1)?.coerceAtLeast(1) ?: 1,
            maxPeople = participants?.optInt("max_length")?.takeIf { it > 0 },
            takesName = name?.optBoolean("allowed") == true,
            needsName = name?.optBoolean("required") == true,
            nameMaxLength = name?.optInt("max_length")?.takeIf { it > 0 },
        )
    }

    /**
     * Creates a group on a messenger with these people, by their IDs on it or their Matrix users of the bridge: the room
     * of the group.
     */
    suspend fun createGroup(bridge: String, type: String, participants: List<String>, name: String?): String {
        val body = JSONObject().put("participants", JSONArray(participants))
        if (!name.isNullOrBlank()) body.put("name", JSONObject().put("name", name))
        return call(bridge, "/v3/create_group/${type.encoded()}", body).optString("mxid").ifEmpty { error("The group wasn't created") }
    }

    private fun JSONArray?.contacts(): List<BridgeContact> = objects().map { contact ->
        val identifiers = contact.optJSONArray("identifiers")?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()
        BridgeContact(
            id = contact.optString("id"),
            name = contact.optString("name").ifEmpty { identifiers.firstOrNull() ?: contact.optString("id") },
            avatarUrl = contact.optString("avatar_url").takeIf { it.isNotEmpty() },
            identifiers = identifiers,
            dmRoomId = contact.optString("dm_room_mxid").takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Asks the bridge for an older part of a chat's history, put before what's there: [Backfill.More] when it brought
     * some, [Backfill.Done] when there's nothing older (the whole chat is there), [Backfill.Unsupported] for a bridge
     * that can't.
     */
    suspend fun backfill(bridge: String, roomId: String): Backfill {
        val (code, json) = request(bridge, "/v3/backfill/$roomId", JSONObject())
        return when {
            code == 204 -> Backfill.Done
            code in 200..299 -> Backfill.More
            json.optString("errcode") == "M_UNRECOGNIZED" -> Backfill.Unsupported
            else -> error(json.optString("error").ifEmpty { "The bridge answered $code" })
        }
    }

    private suspend fun call(bridge: String, path: String, body: JSONObject? = null): JSONObject {
        val (code, json) = request(bridge, path, body)
        if (code !in 200..299) error(json.optString("error").ifEmpty { "The bridge answered $code" })
        return json
    }

    private suspend fun request(bridge: String, path: String, body: JSONObject?): Pair<Int, JSONObject> =
        requestUrl("/_synapse/client/telemat/bridge?bridge=${bridge.encoded()}&path=${path.encoded()}", body)

    private suspend fun requestUrl(pathAndQuery: String, body: JSONObject?): Pair<Int, JSONObject> =
        access.tokens.withAccessToken(access.sessionId) { token ->
            withContext(Dispatchers.IO) {
                val url = access.homeserverUrl.trimEnd('/') + pathAndQuery
                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .apply { if (body != null) post(body.toString().toRequestBody("application/json".toMediaType())) }
                    .build()
                client.newCall(request).execute().use { response ->
                    response.code to runCatching { JSONObject(response.body.string()) }.getOrDefault(JSONObject())
                }
            }
        }
}

/** How an account is doing, in words: connected and up to date, bringing in its history, or what's wrong. */
fun accountStateText(state: String?): String = when (state) {
    null, "CONNECTED" -> "connected, up to date"
    "CONNECTING" -> "connecting"
    "BACKFILLING" -> "bringing in the history"
    "BAD_CREDENTIALS", "LOGGED_OUT" -> "signed out, connect again"
    "TRANSIENT_DISCONNECT", "UNKNOWN_ERROR" -> "not syncing, having trouble"
    else -> state.lowercase().replace('_', ' ')
}

/** Whether the account's chats aren't coming in until the user does something, like signing in again. */
val BridgeLogin.needsAttention: Boolean
    get() = state in setOf("BAD_CREDENTIALS", "LOGGED_OUT", "TRANSIENT_DISCONNECT", "UNKNOWN_ERROR")

private fun String.encoded(): String = URLEncoder.encode(this, "UTF-8")

/** A text of the API: a plain string, or a localisable message with its text. */
internal fun Any?.asText(): String = when (this) {
    is String -> this
    is JSONObject -> optString("text").ifEmpty { optString("message") }
    else -> ""
}

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
