/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import timber.log.Timber
import java.io.IOException

/** Reads and writes the account's data, as raw JSON objects by event type. */
interface AccountDataStore {
    suspend fun get(type: String): Result<String?>
    suspend fun set(type: String, content: String): Result<Unit>

    /** The contents that come with the sync, also this device's own once the server has them. */
    fun changes(type: String): Flow<String>

    /** Returns once what the account has is here, which takes a moment after signing in; false when it doesn't come. */
    suspend fun awaitSynced(): Boolean
}

/**
 * One event of the account's data, which any device can change. Changes made here go one after another, each on top of
 * the one before, and show at once: the store only has them when the sync brings them back.
 */
internal class AccountDataDocument(
    private val type: String,
    private val store: AccountDataStore,
    scope: CoroutineScope,
) {
    private val _content = MutableStateFlow(EMPTY)
    val content: StateFlow<JsonObject> = _content.asStateFlow()

    private val isLoaded = CompletableDeferred<Unit>()
    private val changing = Mutex()

    // Written here, but not back with the sync yet.
    private val pending = mutableListOf<JsonObject>()

    init {
        scope.launch {
            store.changes(type).collect { raw -> parse(raw)?.let(::onSynced) }
        }
        scope.launch {
            readStored()
            isLoaded.complete(Unit)
        }
    }

    /** The content, once it's read from the store. */
    suspend fun load(): JsonObject {
        isLoaded.await()
        return _content.value
    }

    suspend fun change(edit: (JsonObject) -> JsonObject): Result<Unit> {
        isLoaded.await()
        return changing.withLock {
            // What other devices wrote may only not be here yet, and this would replace it.
            if (_content.value == EMPTY) {
                if (!store.awaitSynced()) return@withLock Result.failure(IOException("Not synced yet"))
                readStored()
            }
            val before = _content.value
            val after = edit(before)
            if (after == before) return@withLock Result.success(Unit)
            synchronized(pending) { pending += after }
            store.set(type, after.toString())
                .onSuccess { _content.value = after }
                .onFailure {
                    Timber.w(it, "Failed to write $type")
                    synchronized(pending) { pending -= after }
                }
        }
    }

    private suspend fun readStored() {
        val stored = store.get(type)
            .onFailure { Timber.w(it, "Failed to read $type") }
            .getOrNull()
            ?.let(::parse)
        // Unless a newer one came with the sync meanwhile.
        if (stored != null) _content.compareAndSet(EMPTY, stored)
    }

    private fun onSynced(synced: JsonObject) {
        val isOutdated = synchronized(pending) {
            val index = pending.indexOf(synced)
            if (index >= 0) pending.subList(0, index + 1).clear()
            // An own one from before the last.
            index >= 0 && pending.isNotEmpty()
        }
        if (!isOutdated) _content.value = synced
    }

    private fun parse(raw: String): JsonObject? = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()

    companion object {
        private val EMPTY = JsonObject(emptyMap())
    }
}
