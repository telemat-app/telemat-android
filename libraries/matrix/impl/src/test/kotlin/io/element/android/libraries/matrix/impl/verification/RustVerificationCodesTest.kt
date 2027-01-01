/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.verification

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.verification.VerificationCode
import io.element.android.libraries.matrix.api.verification.WrongVerificationCodeException
import org.json.JSONObject
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

private const val CODE = "0123456789ABCDEF"
private const val ME = "@me:hs"

@RunWith(AndroidJUnit4::class)
class RustVerificationCodesTest {
    @Test
    fun `only the code opens what it sealed`() {
        val sealed = RustVerificationCodes.seal("secret", CODE, ME)
        assertThat(sealed.toString()).doesNotContain("secret")
        assertThat(RustVerificationCodes.unseal(sealed, CODE, ME)).isEqualTo("secret")
        assertThrows(WrongVerificationCodeException::class.java) { RustVerificationCodes.unseal(sealed, CODE.reversed(), ME) }
        assertThrows(WrongVerificationCodeException::class.java) { RustVerificationCodes.unseal(sealed, CODE, "@you:hs") }
    }

    // The same as in the web app's verifyCode.test.ts
    @Test
    fun `it reads what the web app wrote`() {
        val sealed = JSONObject()
            .put("salt", "AQEBAQEBAQEBAQEBAQEBAQ")
            .put("iv", "AgICAgICAgICAgIC")
            .put("ciphertext", "sLevAj7sEGtEklOLLSqix4v+y8n7FtvpTm8")
        assertThat(RustVerificationCodes.unseal(sealed, CODE, ME)).isEqualTo("{\"a\":\"ž\"}")
    }

    @Test
    fun `letters that look like digits are read as these`() {
        assertThat(VerificationCode.normalize("o1-iL 9z")).isEqualTo("01119Z")
        assertThat(VerificationCode("ABCDEFGHJKMNPQRS", 0).formatted).isEqualTo("ABCD-EFGH-JKMN-PQRS")
    }
}
