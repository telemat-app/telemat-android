/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.api.reminders

import io.element.android.libraries.matrix.api.MatrixClient

/** Notifies when the time of a reminder comes, also while the app isn't running. */
interface ReminderAlarms {
    /** Keeps the alarms as the account's reminders are, for as long as the client lives. */
    fun follow(client: MatrixClient)
}
