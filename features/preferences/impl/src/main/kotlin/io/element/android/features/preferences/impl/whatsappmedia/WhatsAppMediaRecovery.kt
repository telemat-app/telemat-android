/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.whatsappmedia

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.withAccessToken
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import timber.log.Timber
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface WhatsAppMediaRecoveryState {
    data object Idle : WhatsAppMediaRecoveryState

    /**
     * @param missing how many files the WhatsApp bridge couldn't bring over.
     * @param scanned files of the folder looked at so far.
     * @param recovered files found in the folder and put in place of the bridge's notice.
     */
    data class Running(val missing: Int, val scanned: Int, val recovered: Int) : WhatsAppMediaRecoveryState
    data class Done(val missing: Int, val scanned: Int, val recovered: Int) : WhatsAppMediaRecoveryState
    data class Failed(val reason: String) : WhatsAppMediaRecoveryState
}

// The WhatsApp bridge's provisioning API, passed on by the homeserver's stt_proxy Synapse module.
private const val MISSING_MEDIA_PATH = "/_synapse/client/seva/whatsapp/missing-media"
private const val LOCAL_MEDIA_PATH = "/_synapse/client/seva/whatsapp/local-media"
private const val UPLOAD_PATH = "/_matrix/media/v3/upload"

/** Where WhatsApp keeps the files of chats, offered first in the folder picker. */
val WHATSAPP_MEDIA_FOLDER: Uri = DocumentsContract.buildDocumentUri(
    "com.android.externalstorage.documents",
    "primary:Android/media/com.whatsapp/WhatsApp/Media",
)

/**
 * Brings over the media WhatsApp can no longer send the bridge, e.g. old photos the phone can't re-upload, from the
 * copies in the phone's WhatsApp folder: the bridge knows the SHA-256 of every file it misses, so only the files with
 * a matching size are read, and only exact matches leave the phone. Runs for the session, not the screen.
 */
@SingleIn(SessionScope::class)
@Inject
class WhatsAppMediaRecovery(
    @ApplicationContext private val context: Context,
    private val sessionId: SessionId,
    private val sessionStore: SessionStore,
    private val dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val homeserverTokens: HomeserverTokens,
    okHttpClient: OkHttpClient,
) {
    private val httpClient = okHttpClient.newBuilder().writeTimeout(5, TimeUnit.MINUTES).readTimeout(2, TimeUnit.MINUTES).build()
    private val state = MutableStateFlow<WhatsAppMediaRecoveryState>(WhatsAppMediaRecoveryState.Idle)
    val stateFlow: StateFlow<WhatsAppMediaRecoveryState> = state.asStateFlow()
    private var job: Job? = null

    fun start(folder: Uri) {
        if (job?.isActive == true) return
        job = sessionCoroutineScope.launch(dispatchers.io) {
            try {
                recover(folder)
            } catch (e: Exception) {
                Timber.w(e, "WhatsApp media recovery failed")
                state.value = WhatsAppMediaRecoveryState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun recover(folder: Uri) {
        val session = sessionStore.getSession(sessionId.value) ?: error("No session")
        val homeserver = session.homeserverUrl.trimEnd('/')
        val (code, body) = homeserverTokens.withAccessToken(sessionId) { token ->
            withContext(dispatchers.io) {
                val request = Request.Builder().url(homeserver + MISSING_MEDIA_PATH).header("Authorization", "Bearer $token").build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        check(code in 200..299) { "The bridge answered $code" }
        val missing = JSONObject(body).getJSONArray("media").let { media -> (0 until media.length()).map { media.getJSONObject(it) } }
        // Size -> the hashes of the missing files of that size.
        val wanted = HashMap<Long, MutableSet<String>>()
        missing.forEach { wanted.getOrPut(it.optLong("size")) { HashSet() } += it.getString("sha256") }
        state.value = WhatsAppMediaRecoveryState.Running(missing = missing.size, scanned = 0, recovered = 0)

        val resolver = context.contentResolver
        val treeId = DocumentsContract.getTreeDocumentId(folder)
        val pending = ArrayDeque(listOf(treeId))
        while (pending.isNotEmpty() && sessionCoroutineScope.isActive) {
            val parent = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, parent)
            val columns = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            )
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0)
                    val mimeType = cursor.getString(1)
                    if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending += docId
                        continue
                    }
                    val size = cursor.getLong(2)
                    val hashes = wanted[size]
                    if (hashes != null && hashes.isNotEmpty()) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, docId)
                        val sha256 = sha256(uri)
                        // The token as it is now: where the sign-in is MAS it's renewed every few minutes.
                        val auth = "Bearer ${homeserverTokens.accessToken(sessionId)}"
                        if (sha256 in hashes && replace(homeserver, auth, uri, sha256, mimeType, cursor.getString(3), size)) {
                            hashes -= sha256
                            state.update { (it as? WhatsAppMediaRecoveryState.Running)?.copy(recovered = it.recovered + 1) ?: it }
                        }
                    }
                    state.update { (it as? WhatsAppMediaRecoveryState.Running)?.copy(scanned = it.scanned + 1) ?: it }
                }
            }
        }
        state.update {
            (it as? WhatsAppMediaRecoveryState.Running)?.let { running ->
                WhatsAppMediaRecoveryState.Done(missing = running.missing, scanned = running.scanned, recovered = running.recovered)
            } ?: it
        }
    }

    private fun sha256(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        } ?: return ""
        return Base64.encodeToString(digest.digest(), Base64.NO_WRAP)
    }

    /** Uploads the file to the homeserver and has the bridge put it in place of its notice. */
    private fun replace(homeserver: String, auth: String, uri: Uri, sha256: String, mimeType: String?, name: String?, size: Long): Boolean {
        val contentType = (mimeType ?: "application/octet-stream").toMediaTypeOrNull()
        val body = object : RequestBody() {
            override fun contentType(): MediaType? = contentType
            override fun contentLength(): Long = size
            override fun writeTo(sink: BufferedSink) {
                context.contentResolver.openInputStream(uri)?.source()?.use { sink.writeAll(it) }
            }
        }
        val upload = Request.Builder()
            .url(homeserver + UPLOAD_PATH + "?filename=" + URLEncoder.encode(name ?: "file", "UTF-8"))
            .header("Authorization", auth)
            .post(body)
            .build()
        val mxc = httpClient.newCall(upload).execute().use { response ->
            if (!response.isSuccessful) {
                Timber.w("Uploading $name failed: ${response.code}")
                return false
            }
            JSONObject(response.body.string()).getString("content_uri")
        }
        val request = Request.Builder()
            .url(homeserver + LOCAL_MEDIA_PATH)
            .header("Authorization", auth)
            .post(JSONObject().put("sha256", sha256).put("mxc", mxc).toString().toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        return httpClient.newCall(request).execute().use { response ->
            response.isSuccessful && JSONObject(response.body.string()).optInt("replaced") > 0
        }
    }
}
