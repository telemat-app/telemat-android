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
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber

/**
 * Telemat's settings that follow the account to every device and app, the web one included: kept in the
 * `app.telemat.settings` account data (telemat-server docs/FORMAT.md), and copied to this device's preferences.
 */
object TelematSettings {
    private const val ACCOUNT_DATA_TYPE = "app.telemat.settings"
    private const val SEND_VOICE_TRANSCRIPT = "send_voice_transcript"
    private const val PHOTO_GROUPS = "photo_groups"
    private const val SERVER_TRANSCRIPTION = "server_transcription"
    private const val TRANSCRIPTION_LANGUAGES = "transcription_languages"
    private const val TRANSCRIPTION_EXCLUDED = "transcription_excluded"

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

    suspend fun languages(client: MatrixClient): Languages {
        val settings = read(client) ?: return Languages()
        fun codes(key: String) = settings.optJSONArray(key)?.let { array -> List(array.length()) { array.optString(it) } }.orEmpty()
        return Languages(codes(TRANSCRIPTION_LANGUAGES), codes(TRANSCRIPTION_EXCLUDED))
    }

    suspend fun setLanguages(client: MatrixClient, languages: Languages) = write(client) {
        put(TRANSCRIPTION_LANGUAGES, JSONArray(languages.spoken))
        put(TRANSCRIPTION_EXCLUDED, JSONArray(languages.excluded))
    }

    /** Applies the settings kept on the account, which another device or app may have changed, to this device. */
    suspend fun pull(client: MatrixClient, store: AppPreferencesStore) {
        val settings = read(client) ?: return
        if (settings.has(SEND_VOICE_TRANSCRIPT)) store.setSendVoiceTranscript(settings.optBoolean(SEND_VOICE_TRANSCRIPT))
        if (settings.has(SERVER_TRANSCRIPTION)) store.setServerTranscription(settings.optBoolean(SERVER_TRANSCRIPTION))
        when (settings.optString(PHOTO_GROUPS)) {
            "auto" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Auto)
            "gallery" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Gallery)
            "collapsed" -> store.setPhotoGroupDisplay(PhotoGroupDisplay.Collapsed)
        }
    }

    suspend fun setSendVoiceTranscript(client: MatrixClient, enabled: Boolean) = write(client) { put(SEND_VOICE_TRANSCRIPT, enabled) }

    /**
     * Turns sending audio to the server's speech-to-text on or off, here and on the account. Sending voice messages
     * with their text needs it, so it's turned off with it.
     */
    suspend fun setServerTranscription(client: MatrixClient, store: AppPreferencesStore, enabled: Boolean) {
        store.setServerTranscription(enabled)
        if (!enabled) store.setSendVoiceTranscript(false)
        write(client) {
            put(SERVER_TRANSCRIPTION, enabled)
            if (!enabled) put(SEND_VOICE_TRANSCRIPT, false)
        }
    }

    suspend fun setPhotoGroups(client: MatrixClient, display: PhotoGroupDisplay) = write(client) {
        put(
            PHOTO_GROUPS,
            when (display) {
                PhotoGroupDisplay.Auto -> "auto"
                PhotoGroupDisplay.Gallery -> "gallery"
                PhotoGroupDisplay.Collapsed -> "collapsed"
            },
        )
    }

    private suspend fun read(client: MatrixClient): JSONObject? =
        client.getAccountData(ACCOUNT_DATA_TYPE).getOrNull()?.let { runCatching { JSONObject(it) }.getOrNull() }

    private suspend fun write(client: MatrixClient, update: JSONObject.() -> Unit) {
        val settings = (read(client) ?: JSONObject()).apply(update)
        client.setAccountData(ACCOUNT_DATA_TYPE, settings.toString())
            .onFailure { Timber.w(it, "Failed to keep the settings on the account") }
    }
}
