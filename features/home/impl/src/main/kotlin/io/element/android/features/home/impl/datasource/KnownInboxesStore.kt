/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.datasource

import android.content.Context
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.home.impl.inbox.Inbox
import io.element.android.features.home.impl.inbox.InboxSummary
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.sessionstorage.api.observer.SessionListener
import io.element.android.libraries.sessionstorage.api.observer.SessionObserver
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The tabs of the last time, to show from the start while the rooms and spaces they come from load. */
interface KnownInboxesStore {
    /** Null when they aren't known yet, right after signing in; empty when there's nothing to split. */
    fun get(sessionId: SessionId): List<InboxSummary>?
    fun set(sessionId: SessionId, inboxes: List<InboxSummary>)
}

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultKnownInboxesStore(
    @ApplicationContext context: Context,
    sessionObserver: SessionObserver,
) : KnownInboxesStore {
    // Not a data store: it has to be there for the first frame.
    private val preferences = context.getSharedPreferences("telemat_known_inboxes", Context.MODE_PRIVATE)

    init {
        sessionObserver.addListener(object : SessionListener {
            override suspend fun onSessionDeleted(userId: String, wasLastSession: Boolean) {
                preferences.edit { remove(userId) }
            }
        })
    }

    override fun get(sessionId: SessionId): List<InboxSummary>? {
        val json = preferences.getString(sessionId.value, null) ?: return null
        return try {
            val array = JSONArray(json)
            List(array.length()) { i ->
                val item = array.getJSONObject(i)
                InboxSummary(Inbox.fromKey(item.getString("key")), unreadChats = 0, label = item.optString("label").ifEmpty { null })
            }
        } catch (_: JSONException) {
            null
        }
    }

    override fun set(sessionId: SessionId, inboxes: List<InboxSummary>) {
        val array = JSONArray()
        inboxes.forEach { array.put(JSONObject().put("key", it.inbox.key).put("label", it.label.orEmpty())) }
        preferences.edit { putString(sessionId.value, array.toString()) }
    }
}
