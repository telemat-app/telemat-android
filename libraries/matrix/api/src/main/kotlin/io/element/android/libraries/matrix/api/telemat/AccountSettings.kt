/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import io.element.android.libraries.matrix.api.core.RoomId
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** Which messages can be taken back for some seconds before they're sent. */
enum class UndoSend(val key: String) {
    Off("off"),
    /** Those the messengers' apps can't take back without a trace. */
    Bridged("bridged"),
    All("all"),
}

/** The languages offered for transcription, by their ISO 639-1 codes, which Whisper knows them by. */
val TRANSCRIPTION_LANGUAGES = listOf(
    "uk" to "Ukrainian", "en" to "English", "ru" to "Russian", "cs" to "Czech", "sk" to "Slovak", "pl" to "Polish",
    "de" to "German", "fr" to "French", "es" to "Spanish", "it" to "Italian", "pt" to "Portuguese", "nl" to "Dutch",
    "tr" to "Turkish", "vi" to "Vietnamese", "ar" to "Arabic", "zh" to "Chinese", "ja" to "Japanese",
)

/** How calls are recorded, and whether to send the recording to the chat or save it on the device. */
data class CallRecordingSetting(val withPicture: Boolean = true, val toChat: Boolean = true)

/** The settings that follow the account; null for those never set. */
data class AccountSettingsValues(
    val sendVoiceTranscript: Boolean? = null,
    val serverTranscription: Boolean? = null,
    /** "auto", "gallery" or "collapsed". */
    val photoGroups: String? = null,
    val transcriptionLanguages: List<String> = emptyList(),
    val transcriptionExcluded: List<String> = emptyList(),
    val undoSend: UndoSend = UndoSend.Bridged,
    val quickReplies: List<String> = emptyList(),
    /** Whether the homeserver keeps copies of deleted messages for the user; null for its default. */
    val keepDeleted: Boolean? = null,
    /** By the space of the tab, or [ALL_CHATS]. */
    val notifyHours: Map<String, NotifyHours> = emptyMap(),
    /** Whether the server may translate and sum up messages of encrypted chats; null until asked. */
    val serverAssistant: Boolean? = null,
    /** The language to translate to; null for the app's. */
    val assistantLanguage: String? = null,
    /** Whether the server sums up the user's transcribed calls; null until asked. */
    val callSummary: Boolean? = null,
    /** Null until the first recording. */
    val callRecording: CallRecordingSetting? = null,
    val wallpaper: WallpaperSetting = WallpaperSetting(),
    /** The backgrounds of chats with their own, "none" for a plain one. */
    val chatWallpapers: Map<RoomId, String> = emptyMap(),
    /** The user's own names for chats, which the chats have everywhere in the app. */
    val chatNames: Map<RoomId, String> = emptyMap(),
    /** By a chat with the person. */
    val birthdays: Map<RoomId, Birthday> = emptyMap(),
    /** Whether to remind of birthdays the day before too. */
    val birthdayDayBefore: Boolean = false,
    val calm: CalmSetting = CalmSetting(),
)

/** How often it's looked whether the evening or the focus began or ended. */
private val CALM_CHECK = 20.seconds

class AccountSettings internal constructor(private val document: AccountDataDocument, scope: CoroutineScope) {
    val flow: StateFlow<AccountSettingsValues> = flow {
        // What's unset is only known to be once they're read.
        document.load()
        emitAll(document.content)
    }
        .map(::parseSettings)
        .stateIn(scope, SharingStarted.Eagerly, AccountSettingsValues())

    /** How calm the app is, as the time goes on. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val calm: Flow<CalmState> = flow
        .map { it.calm }
        .distinctUntilChanged()
        .transformLatest { setting ->
            do {
                emit(setting.at(LocalDateTime.now()))
                if (setting.changesWithTime) delay(CALM_CHECK)
            } while (setting.changesWithTime)
        }
        .distinctUntilChanged()

    /** The settings, once they're read from the store. */
    suspend fun load(): AccountSettingsValues = parseSettings(document.load())

    suspend fun setSendVoiceTranscript(enabled: Boolean) = set("send_voice_transcript" to JsonPrimitive(enabled))

    /** Voice messages can't be sent with their text without it, so that's turned off with it. */
    suspend fun setServerTranscription(enabled: Boolean) = if (enabled) {
        set("server_transcription" to JsonPrimitive(true))
    } else {
        set("server_transcription" to JsonPrimitive(false), "send_voice_transcript" to JsonPrimitive(false))
    }

    suspend fun setPhotoGroups(value: String) = set("photo_groups" to JsonPrimitive(value))

    suspend fun setTranscriptionLanguages(spoken: List<String>, excluded: List<String>) =
        set("transcription_languages" to spoken.toJson(), "transcription_excluded" to excluded.toJson())

    suspend fun setUndoSend(value: UndoSend) = set("undo_send" to JsonPrimitive(value.key))

    suspend fun setKeepDeleted(enabled: Boolean) = set("keep_deleted" to JsonPrimitive(enabled))

    suspend fun changeQuickReplies(edit: (List<String>) -> List<String>) = document.change { settings ->
        JsonObject(settings + ("quick_replies" to edit(settings["quick_replies"].strings()).toJson()))
    }

    /** Sets when a tab's chats notify, or with null, takes the tab's own hours away. */
    suspend fun setNotifyHours(tab: String, hours: NotifyHours?) = document.change { settings ->
        val others = (settings["notify_hours"] as? JsonObject).orEmpty() - tab
        JsonObject(settings + ("notify_hours" to JsonObject(if (hours == null) others else others + (tab to hours.toJson()))))
    }

    suspend fun setWallpaper(value: WallpaperSetting) = document.change { settings ->
        val others = (settings["wallpaper"] as? JsonObject).orEmpty()
        val wallpaper = mapOf(
            "id" to JsonPrimitive(value.id ?: "none"),
            "strength" to JsonPrimitive(value.strength.key),
            "holidays" to JsonPrimitive(value.holidays),
            "hourly" to JsonPrimitive(value.hourly),
            "since" to JsonPrimitive(value.since),
        )
        JsonObject(settings + ("wallpaper" to JsonObject(others + wallpaper)))
    }

    /** Gives [chats], one or all those with a person, their own background, "none" for a plain one, or with null, takes it away. */
    suspend fun setChatWallpaper(chats: List<RoomId>, id: String?) = setForChats("chat_wallpapers", chats.associateWith { id })

    /** Gives [chats], one or all those with a person, the user's own name, or with null, takes it away. Gives a way back. */
    suspend fun setChatName(chats: List<RoomId>, name: String?): Result<suspend () -> Result<Unit>> {
        val before = flow.value.chatNames
        return setForChats("chat_names", chats.associateWith { name?.trim()?.ifEmpty { null } })
            .map { suspend { setForChats("chat_names", chats.associateWith { before[it] }) } }
    }

    private suspend fun setForChats(key: String, values: Map<RoomId, String?>) = document.change { settings ->
        val others = (settings[key] as? JsonObject).orEmpty() - values.keys.map { it.value }.toSet()
        val own = values.mapNotNull { (roomId, value) -> value?.let { roomId.value to JsonPrimitive(it) } }
        JsonObject(settings + (key to JsonObject(others + own)))
    }

    suspend fun changeCalm(edit: (CalmSetting) -> CalmSetting) = document.change { settings ->
        JsonObject(settings + ("calm" to edit(parseCalm(settings["calm"])).toJson()))
    }

    /** Writes birthdays down for the people without one; [chatsOf] gives every chat with a chat's person. Gives how many are new. */
    suspend fun addBirthdays(found: Map<RoomId, Birthday>, chatsOf: (RoomId) -> List<RoomId>): Result<Int> {
        var added = emptyMap<String, JsonElement>()
        return document.change { settings ->
            val known = (settings["birthdays"] as? JsonObject).orEmpty()
            added = found.filterKeys { roomId -> chatsOf(roomId).none { it.value in known } }
                .entries.associate { (roomId, birthday) -> roomId.value to JsonPrimitive(birthday.toString()) }
            if (added.isEmpty()) settings else JsonObject(settings + ("birthdays" to JsonObject(known + added)))
        }.map { added.size }
    }

    /** Writes a person's birthday down, by their [chats]; null takes it away. */
    suspend fun setBirthday(chats: List<RoomId>, birthday: Birthday?) = document.change { settings ->
        val others = (settings["birthdays"] as? JsonObject).orEmpty() - chats.map { it.value }.toSet()
        val own = listOfNotNull(birthday?.let { chats.first().value to JsonPrimitive(it.toString()) })
        JsonObject(settings + ("birthdays" to JsonObject(others + own)))
    }

    suspend fun setBirthdayDayBefore(enabled: Boolean) = set("birthday_day_before" to JsonPrimitive(enabled))

    suspend fun setServerAssistant(enabled: Boolean) = set("server_assistant" to JsonPrimitive(enabled))

    suspend fun setAssistantLanguage(code: String) = set("assistant_language" to JsonPrimitive(code))

    suspend fun setCallSummary(enabled: Boolean) = set("call_summary" to JsonPrimitive(enabled))

    suspend fun setCallRecording(value: CallRecordingSetting) = set(
        "call_recording" to JsonObject(
            mapOf("picture" to JsonPrimitive(value.withPicture), "to" to JsonPrimitive(if (value.toChat) "chat" else "device"))
        )
    )

    private suspend fun set(vararg values: Pair<String, JsonElement>): Result<Unit> = document.change { JsonObject(it + values) }
}

private fun parseSettings(settings: JsonObject) = AccountSettingsValues(
    sendVoiceTranscript = settings["send_voice_transcript"].boolean(),
    serverTranscription = settings["server_transcription"].boolean(),
    photoGroups = settings["photo_groups"].string(),
    transcriptionLanguages = settings["transcription_languages"].strings(),
    transcriptionExcluded = settings["transcription_excluded"].strings(),
    undoSend = settings["undo_send"].string().let { key -> UndoSend.entries.find { it.key == key } } ?: UndoSend.Bridged,
    quickReplies = settings["quick_replies"].strings(),
    keepDeleted = settings["keep_deleted"].boolean(),
    notifyHours = (settings["notify_hours"] as? JsonObject).orEmpty()
        .mapNotNull { (tab, hours) -> (hours as? JsonObject)?.toNotifyHours()?.let { tab to it } }
        .toMap(),
    serverAssistant = settings["server_assistant"].boolean(),
    assistantLanguage = settings["assistant_language"].string(),
    callSummary = settings["call_summary"].boolean(),
    callRecording = (settings["call_recording"] as? JsonObject)?.let {
        CallRecordingSetting(withPicture = it["picture"].boolean() != false, toChat = it["to"].string() != "device")
    },
    wallpaper = (settings["wallpaper"] as? JsonObject).orEmpty().let { wallpaper ->
        WallpaperSetting(
            id = wallpaper["id"].string() ?: DEFAULT_ORNAMENT,
            strength = WallpaperStrength.entries.find { it.key == wallpaper["strength"].string() } ?: WallpaperStrength.Medium,
            holidays = wallpaper["holidays"].boolean() == true,
            hourly = wallpaper["hourly"].boolean() != false,
            since = (wallpaper["since"] as? JsonPrimitive)?.longOrNull ?: 0,
        )
    },
    birthdays = (settings["birthdays"] as? JsonObject).orEmpty()
        .mapNotNull { (roomId, text) -> text.string()?.let(Birthday::parse)?.let { RoomId(roomId) to it } }
        .toMap(),
    birthdayDayBefore = settings["birthday_day_before"].boolean() == true,
    calm = parseCalm(settings["calm"]),
    chatWallpapers = settings["chat_wallpapers"].byChat(),
    chatNames = settings["chat_names"].byChat().filterValues { it.isNotBlank() },
)

private fun JsonElement?.byChat(): Map<RoomId, String> = (this as? JsonObject).orEmpty()
    .mapNotNull { (roomId, value) -> value.string()?.let { RoomId(roomId) to it } }
    .toMap()

private fun parseCalm(element: JsonElement?): CalmSetting {
    val calm = (element as? JsonObject).orEmpty()
    val evening = (calm["evening"] as? JsonObject).orEmpty()
    val focus = (calm["focus"] as? JsonObject).orEmpty()
    return CalmSetting(
        dots = calm["dots"].boolean() == true,
        hidePreviews = calm["hide_previews"].boolean() == true,
        evening = evening["from"].string()?.let { from -> evening["to"].string()?.let { EveningHours(from, it) } },
        digest = calm["digest"].strings(),
        focus = Focus(isOn = focus["on"].boolean() == true, until = (focus["until"] as? JsonPrimitive)?.longOrNull),
    )
}

private fun CalmSetting.toJson() = JsonObject(
    buildMap {
        put("dots", JsonPrimitive(dots))
        put("hide_previews", JsonPrimitive(hidePreviews))
        evening?.let { put("evening", JsonObject(mapOf("from" to JsonPrimitive(it.from), "to" to JsonPrimitive(it.to)))) }
        put("digest", digest.toJson())
        put("focus", JsonObject(listOfNotNull("on" to JsonPrimitive(focus.isOn), focus.until?.let { "until" to JsonPrimitive(it) }).toMap()))
    }
)

private fun JsonObject.toNotifyHours(): NotifyHours? {
    return NotifyHours(
        days = (get("days") as? JsonArray ?: return null).mapNotNull { (it as? JsonPrimitive)?.intOrNull }.filter { it in 1..7 }.toSet(),
        from = get("from").string() ?: return null,
        to = get("to").string() ?: return null,
    )
}

private fun NotifyHours.toJson() = JsonObject(
    mapOf("days" to JsonArray(days.sorted().map { JsonPrimitive(it) }), "from" to JsonPrimitive(from), "to" to JsonPrimitive(to))
)

internal fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.contentOrNull
private fun JsonElement?.boolean(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
internal fun JsonElement?.strings(): List<String> = (this as? JsonArray).orEmpty().mapNotNull { it.string() }
internal fun Collection<String>.toJson() = JsonArray(map { JsonPrimitive(it) })
