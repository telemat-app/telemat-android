/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.preferences.api.store.AppPreferencesStore
import io.element.android.libraries.preferences.api.store.PhotoGroupDisplay
import kotlinx.coroutines.flow.distinctUntilChangedBy

/**
 * Telemat's settings that follow the account to every device and app, the web one included: kept in the
 * `app.telemat.settings` account data (telemat-server docs/FORMAT.md), and copied to this device's preferences.
 */
object TelematSettings {
    /** The languages offered for transcription, by their ISO 639-1 codes, which Whisper knows them by. */
    val LANGUAGES = listOf(
        "uk" to "Ukrainian", "en" to "English", "ru" to "Russian", "cs" to "Czech", "sk" to "Slovak", "pl" to "Polish",
        "de" to "German", "fr" to "French", "es" to "Spanish", "it" to "Italian", "pt" to "Portuguese", "nl" to "Dutch",
        "tr" to "Turkish", "vi" to "Vietnamese", "ar" to "Arabic", "zh" to "Chinese", "ja" to "Japanese",
    )

    /**
     * The languages the user's voice messages are in, and those speech is never taken to be in (e.g. Russian, so
     * Ukrainian isn't written as Russian): the server's speech-to-text reads them from the account.
     */
    data class Languages(val spoken: List<String> = emptyList(), val excluded: List<String> = emptyList())

    suspend fun languages(client: MatrixClient): Languages =
        client.telemat.settings.load().let { Languages(it.transcriptionLanguages, it.transcriptionExcluded) }

    suspend fun setLanguages(client: MatrixClient, languages: Languages) {
        client.telemat.settings.setTranscriptionLanguages(languages.spoken, languages.excluded)
    }

    /** Applies the settings kept on the account, which another device or app may change, to this device; doesn't end. */
    suspend fun follow(client: MatrixClient, store: AppPreferencesStore) {
        client.telemat.settings.load()
        client.telemat.settings.flow
            .distinctUntilChangedBy { Triple(it.sendVoiceTranscript, it.serverTranscription, it.photoGroups) }
            .collect { settings ->
                settings.sendVoiceTranscript?.let { store.setSendVoiceTranscript(it) }
                settings.serverTranscription?.let { store.setServerTranscription(it) }
                when (settings.photoGroups) {
                    "auto" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Auto)
                    "gallery" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Gallery)
                    "collapsed" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Collapsed)
                }
            }
    }

    suspend fun setSendVoiceTranscript(client: MatrixClient, enabled: Boolean) {
        client.telemat.settings.setSendVoiceTranscript(enabled)
    }

    /**
     * Turns sending audio to the server's speech-to-text on or off, here and on the account. Sending voice messages
     * with their text needs it, so it's turned off with it.
     */
    suspend fun setServerTranscription(client: MatrixClient, store: AppPreferencesStore, enabled: Boolean) {
        store.setServerTranscription(enabled)
        if (!enabled) store.setSendVoiceTranscript(false)
        client.telemat.settings.setServerTranscription(enabled)
    }

    suspend fun setPhotoGroups(client: MatrixClient, display: PhotoGroupDisplay) {
        client.telemat.settings.setPhotoGroups(
            when (display) {
                PhotoGroupDisplay.Auto -> "auto"
                PhotoGroupDisplay.Gallery -> "gallery"
                PhotoGroupDisplay.Collapsed -> "collapsed"
            }
        )
    }
}
