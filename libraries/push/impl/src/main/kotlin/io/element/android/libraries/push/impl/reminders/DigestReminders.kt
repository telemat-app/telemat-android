/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.impl.reminders

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import io.element.android.libraries.matrix.api.telemat.digestTimes
import java.time.Instant
import java.time.ZoneId

private val DIGEST = EventId("\$digest")

// A reminder is of a chat; this one is of several.
private val NO_ROOM = RoomId("!digest:telemat.app")

/** When groups notify together, as reminders without a message: the last time, in case it was missed, and the next one. */
internal fun digestReminders(settings: AccountSettingsValues, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<TimedReminder> {
    val times = digestTimes(settings.calm.digest, Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()) ?: return emptyList()
    return times.toList().map { TimedReminder(it.atZone(zone).toInstant().toEpochMilli(), DIGEST, NO_ROOM) }
}

internal val TimedReminder.isDigest: Boolean get() = eventId == DIGEST

/** "14 messages in 3 groups" */
internal fun digestTitle(held: List<HeldMessages>): String {
    val messages = held.sumOf { it.count }
    return "$messages ${if (messages == 1) "message" else "messages"} in ${if (held.size == 1) "a group" else "${held.size} groups"}"
}
