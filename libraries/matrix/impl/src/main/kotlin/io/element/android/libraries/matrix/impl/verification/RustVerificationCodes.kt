/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.verification

import android.util.Base64
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.verification.VerificationCode
import io.element.android.libraries.matrix.api.verification.VerificationCodes
import io.element.android.libraries.matrix.api.verification.WrongVerificationCodeException
import io.element.android.libraries.matrix.impl.util.request
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.matrix.rustcomponents.sdk.Client
import org.matrix.rustcomponents.sdk.use
import java.net.URLEncoder
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class RustVerificationCodes(
    private val client: Client,
    private val sessionDispatcher: CoroutineDispatcher,
) : VerificationCodes {
    // Past the SDK's store, whose account data may not be there yet.
    private val path by lazy { "/_matrix/client/v3/user/${URLEncoder.encode(client.userId(), "UTF-8")}/account_data/$TYPE" }

    override suspend fun create(): Result<VerificationCode> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val secrets = client.encryption().use { it.exportSecrets() }
            val random = SecureRandom()
            val code = VerificationCode(
                code = String(CharArray(VerificationCode.LENGTH) { VerificationCode.ALPHABET[random.nextInt(VerificationCode.ALPHABET.length)] }),
                expiresAtMillis = System.currentTimeMillis() + LIFETIME_MILLIS,
            )
            write(seal(secrets, code.code, client.userId()).put("expires_at", code.expiresAtMillis))
            code
        }
    }

    override suspend fun isWaiting(): Result<Boolean> = withContext(sessionDispatcher) {
        runCatchingExceptions { read().has("ciphertext") }
    }

    override suspend fun withdraw(): Result<Unit> = withContext(sessionDispatcher) {
        runCatchingExceptions { write(JSONObject()) }
    }

    override suspend fun enter(text: String): Result<Unit> = withContext(sessionDispatcher) {
        runCatchingExceptions {
            val code = VerificationCode.normalize(text)
            if (code.length != VerificationCode.LENGTH) {
                throw WrongVerificationCodeException("The code has ${VerificationCode.LENGTH} letters and digits.")
            }
            val sealed = read()
            if (!sealed.has("ciphertext") || sealed.optLong("expires_at") < System.currentTimeMillis()) {
                throw WrongVerificationCodeException("The code has expired or was used already. Get a new one on the other device.")
            }
            val secrets = unseal(sealed, code, client.userId())
            client.encryption().use { it.importSecrets(secrets) }
            write(JSONObject())
        }
    }

    private suspend fun read(): JSONObject {
        val (code, json) = client.request(path)
        if (code == 404) return JSONObject()
        return json ?: error("Reading the verification code failed: HTTP $code")
    }

    private suspend fun write(content: JSONObject) {
        val (code, json) = client.request(path, content, method = "PUT")
        json ?: error("Writing the verification code failed: HTTP $code")
    }

    companion object {
        private const val TYPE = "app.telemat.verification_code"
        private const val LIFETIME_MILLIS = 10 * 60 * 1000L
        private const val ITERATIONS = 100_000
        private const val TAG_BITS = 128

        private fun cipher(mode: Int, code: String, salt: ByteArray, iv: ByteArray, userId: String): Cipher {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(code.toCharArray(), salt, ITERATIONS, 256)).encoded
            return Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
                updateAAD(userId.toByteArray())
            }
        }

        internal fun seal(secrets: String, code: String, userId: String): JSONObject {
            val random = SecureRandom()
            val salt = ByteArray(16).also(random::nextBytes)
            val iv = ByteArray(12).also(random::nextBytes)
            val ciphertext = cipher(Cipher.ENCRYPT_MODE, code, salt, iv, userId).doFinal(secrets.toByteArray())
            return JSONObject().put("salt", salt.toBase64()).put("iv", iv.toBase64()).put("ciphertext", ciphertext.toBase64())
        }

        internal fun unseal(sealed: JSONObject, code: String, userId: String): String {
            fun bytes(name: String) = Base64.decode(sealed.getString(name), Base64.DEFAULT)
            return try {
                String(cipher(Cipher.DECRYPT_MODE, code, bytes("salt"), bytes("iv"), userId).doFinal(bytes("ciphertext")))
            } catch (_: GeneralSecurityException) {
                throw WrongVerificationCodeException("This isn't the code the other device shows now.")
            }
        }

        private fun ByteArray.toBase64() = Base64.encodeToString(this, Base64.NO_WRAP or Base64.NO_PADDING)
    }
}
