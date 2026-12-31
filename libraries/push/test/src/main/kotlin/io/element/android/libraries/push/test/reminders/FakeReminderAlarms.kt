/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.push.test.reminders

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.push.api.reminders.ReminderAlarms

class FakeReminderAlarms(
    private val followResult: (MatrixClient) -> Unit = {},
) : ReminderAlarms {
    override fun follow(client: MatrixClient) = followResult(client)
}
