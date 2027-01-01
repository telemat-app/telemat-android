/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.verification

import io.element.android.libraries.matrix.api.verification.VerificationCode
import io.element.android.libraries.matrix.api.verification.VerificationCodes

class FakeVerificationCodes(
    private val code: String = "0123456789ABCDEF",
    private val enterResult: (String) -> Result<Unit> = { Result.success(Unit) },
) : VerificationCodes {
    private var isWaiting = false

    override suspend fun create(): Result<VerificationCode> {
        isWaiting = true
        return Result.success(VerificationCode(code, Long.MAX_VALUE))
    }

    override suspend fun isWaiting(): Result<Boolean> = Result.success(isWaiting)

    override suspend fun withdraw(): Result<Unit> {
        isWaiting = false
        return Result.success(Unit)
    }

    override suspend fun enter(text: String): Result<Unit> = enterResult(text)
}
