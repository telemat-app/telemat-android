/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.transcript

import io.element.android.libraries.matrix.api.core.EventId
import java.util.concurrent.ConcurrentHashMap

/** The key and event type of a voice or video message's text: in the message when forwarded, or an event referring to it. */
const val TRANSCRIPT_KEY = "app.telemat.transcript"

/**
 * The texts of the voice and video messages shown so far, by event: forwarding a message takes its text along
 * (telemat-server docs/FORMAT.md), so whoever receives it can read it too.
 */
object KnownTranscripts {
    private val texts = ConcurrentHashMap<EventId, String>()

    fun put(eventId: EventId, text: String) {
        texts[eventId] = text
    }

    fun get(eventId: EventId): String? = texts[eventId]
}
