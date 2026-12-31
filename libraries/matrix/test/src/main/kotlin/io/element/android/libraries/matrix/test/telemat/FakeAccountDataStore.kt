/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.telemat

import io.element.android.libraries.matrix.api.telemat.AccountDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

class FakeAccountDataStore(
    val contents: MutableMap<String, String> = mutableMapOf(),
) : AccountDataStore {
    private val synced = MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 10)
    var setResult: Result<Unit> = Result.success(Unit)

    override suspend fun get(type: String): Result<String?> = Result.success(contents[type])

    override suspend fun set(type: String, content: String): Result<Unit> = setResult.onSuccess { contents[type] = content }

    override fun changes(type: String): Flow<String> = synced.filter { it.first == type }.map { it.second }

    var awaitSyncedResult: suspend () -> Boolean = { true }
    override suspend fun awaitSynced(): Boolean = awaitSyncedResult()

    suspend fun sync(type: String, content: String) {
        contents[type] = content
        synced.emit(type to content)
    }
}
