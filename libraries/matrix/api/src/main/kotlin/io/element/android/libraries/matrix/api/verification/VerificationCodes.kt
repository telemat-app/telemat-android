/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.verification

/** A code that verifies another device, until [expiresAtMillis]. */
data class VerificationCode(
    val code: String,
    val expiresAtMillis: Long,
) {
    /** In fours, to read and type it. */
    val formatted: String get() = code.chunked(4).joinToString("-")

    companion object {
        /** Without the letters that look like digits (Crockford's base 32): 16 of them are 80 bits. */
        const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        const val LENGTH = 16

        /** What was typed or pasted, without what's between, and with letters that look like digits as these. */
        fun normalize(text: String): String = text.uppercase()
            .replace('O', '0')
            .replace('I', '1')
            .replace('L', '1')
            .filter { it in '0'..'9' || it in 'A'..'Z' }
    }
}

/** A code that doesn't verify this device, with the reason for the user. */
class WrongVerificationCodeException(message: String) : Exception(message)

/**
 * Verifies a device with a code, where the usual request can't get there: a verified device encrypts the account's
 * secrets with a random code and leaves them in the account data, and the new one, where the code is typed, takes them.
 * Shared with Telemat for the web (verifyCode.ts) and described in telemat-server docs/FORMAT.md.
 */
interface VerificationCodes {
    /** A new code for another device. The one before doesn't work any more. */
    suspend fun create(): Result<VerificationCode>

    /** Whether the last code is still there: the other device takes it away once it's verified. */
    suspend fun isWaiting(): Result<Boolean>

    suspend fun withdraw(): Result<Unit>

    /** Verifies this device with the code another one shows. Fails with [WrongVerificationCodeException] if it's wrong. */
    suspend fun enter(text: String): Result<Unit>
}
