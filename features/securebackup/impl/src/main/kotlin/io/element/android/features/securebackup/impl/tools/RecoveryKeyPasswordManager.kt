/*
 * Copyright (c) 2026 Seva.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.securebackup.impl.tools

import android.app.Activity
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPasswordOption
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import dev.zacsweers.metro.Inject
import io.element.android.libraries.matrix.api.core.SessionId
import timber.log.Timber

/**
 * The recovery key in the phone's password manager, such as Google Password Manager or Bitwarden: it's saved in one tap and
 * is offered on the next phone, so nobody has to write it down or type it in.
 */
@Inject
class RecoveryKeyPasswordManager {
    enum class SaveResult {
        Saved,
        Cancelled,

        /** There's no password manager on the phone, or it refused. */
        Unavailable,
    }

    suspend fun save(activity: Activity, sessionId: SessionId, recoveryKey: String): SaveResult {
        return try {
            CredentialManager.create(activity).createCredential(
                context = activity,
                request = CreatePasswordRequest(id = entryName(sessionId), password = recoveryKey),
            )
            SaveResult.Saved
        } catch (_: CreateCredentialCancellationException) {
            SaveResult.Cancelled
        } catch (e: CreateCredentialException) {
            Timber.w("The recovery key was not saved in a password manager: ${e.type}")
            SaveResult.Unavailable
        }
    }

    /** The recovery key saved for [sessionId], if there's one and the user agrees to use it. Shows nothing when there's none. */
    suspend fun find(activity: Activity, sessionId: SessionId): String? {
        return try {
            val option = GetPasswordOption(allowedUserIds = setOf(entryName(sessionId)))
            val response = CredentialManager.create(activity).getCredential(
                context = activity,
                request = GetCredentialRequest(listOf(option)),
            )
            (response.credential as? PasswordCredential)?.takeIf { it.id == entryName(sessionId) }?.password
        } catch (e: GetCredentialException) {
            Timber.d("No recovery key from a password manager: ${e.type}")
            null
        }
    }

    // Not the bare user ID, so it can't be taken for the account's password.
    private fun entryName(sessionId: SessionId) = "Chat backup key of ${sessionId.value}"
}
