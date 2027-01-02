/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** What Telemat keeps on the account for every device and app, the web one included (telemat-server docs/FORMAT.md). */
class Telemat(
    store: AccountDataStore,
    rooms: Flow<List<RoomSummary>>,
    scope: CoroutineScope,
) {
    val settings = AccountSettings(AccountDataDocument("app.telemat.settings", store, scope), scope)
    val people = People(AccountDataDocument("app.telemat.people", store, scope), rooms, scope)

    /** The user's own names for chats; one for a person is for every chat with them. */
    val chatNames: Flow<Map<RoomId, String>> = combine(settings.flow, people.groups) { values, groups ->
        val names = values.chatNames
        names + names.flatMap { (roomId, name) -> groups[roomId].orEmpty().filter { it !in names }.map { it to name } }
    }.distinctUntilChanged()

    /** Which of the user's accounts each chat is from, on the messengers where there are several. */
    val ownAccounts = MutableStateFlow<Map<RoomId, OwnAccount>>(emptyMap())
    val reminders = Reminders(AccountDataDocument("app.telemat.reminders", store, scope), rooms, scope)
}
