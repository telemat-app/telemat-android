/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

/**
 * One of several accounts of the user's on a messenger.
 *
 * @param number its number among them, from 1.
 * @param photo the mxc address of its photo.
 * @param handle its @username or phone number.
 */
data class OwnAccount(val number: Int, val photo: String?, val handle: String? = null) {
    val label: String get() = handle ?: "Account $number"
}

/** Where a chat is: "WhatsApp", or "Instagram as @anna" with several accounts there. */
fun chatPlace(network: String, account: OwnAccount?): String = if (account == null) network else "$network as ${account.label}"
