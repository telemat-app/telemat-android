/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.ownbridge

import android.database.sqlite.SQLiteDatabase
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * A bridge's copy on the server, encrypted with a key only the user's verified devices have: which chat is which, so that
 * the next phone goes on with the same ones instead of bringing them all in again. Neither the sign-in to the messenger
 * nor the bridge's own encryption keys are in it: one signs in again on the next phone.
 */
internal object OwnBridgeBackup {
    /** What the key is derived for, see EncryptionService.deriveKey(). */
    const val PURPOSE = "own_bridge_backup"

    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    /**
     * The tables that don't go along: those of the sign-in, which also tell the messenger's keys, and of the encryption,
     * whose state must never be gone back to.
     */
    private val LEFT_OUT = Regex(
        "user_login|user_portal|backfill_task|crypto_(account|message_index|olm_.*|megolm_.*)|whatsmeow_(?!version|lid_map).*|" +
            "whatsapp_(history_sync|media_backfill).*|telegram_(user|channel)_state"
    )

    fun seal(content: ByteArray, key: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also { SecureRandom().nextBytes(it) }
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(content) } }.toByteArray()
        return nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce).doFinal(zipped)
    }

    /** Fails for another key, or a copy that was changed. */
    fun unseal(sealed: ByteArray, key: ByteArray): ByteArray {
        val zipped = cipher(Cipher.DECRYPT_MODE, key, sealed.copyOf(NONCE_BYTES)).doFinal(sealed, NONCE_BYTES, sealed.size - NONCE_BYTES)
        return GZIPInputStream(zipped.inputStream()).use { it.readBytes() }
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce)) }

    /** A copy of the database of a bridge, which may be running, without what's left out. */
    @RequiresApi(Build.VERSION_CODES.R)
    fun copyDatabase(from: File, to: File) {
        to.delete()
        // Read-only, or Android changes how the database writes, which the bridge relies on.
        SQLiteDatabase.openDatabase(from.path, null, SQLiteDatabase.OPEN_READONLY).use { it.execSQL("VACUUM INTO ?", arrayOf(to.path)) }
        SQLiteDatabase.openDatabase(to.path, null, SQLiteDatabase.OPEN_READWRITE).use { copy ->
            val tables = copy.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { rows ->
                buildList { while (rows.moveToNext()) add(rows.getString(0)) }
            }
            tables.filter { LEFT_OUT.matches(it) }.forEach { copy.delete(it, null, null) }
            // What was deleted is still in the file until then.
            copy.execSQL("VACUUM")
        }
    }

    /** Puts a copy on the server, as the bridge itself. */
    suspend fun upload(homeserverUrl: String, token: String, sealed: ByteArray) = withContext(Dispatchers.IO) {
        val connection = URL("$homeserverUrl/_synapse/client/telemat/own_bridges_backup").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "PUT"
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            connection.setFixedLengthStreamingMode(sealed.size)
            connection.outputStream.use { it.write(sealed) }
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "The server answered ${connection.responseCode}" }
        } finally {
            connection.disconnect()
        }
    }
}
