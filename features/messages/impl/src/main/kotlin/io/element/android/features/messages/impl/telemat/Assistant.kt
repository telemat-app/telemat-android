/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.HomeserverTokens
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.telemat.AccountSettingsValues
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.matrix.api.withAccessToken
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

// Served by the homeserver's Telemat module, which passes the text to a language model next to it.
private const val ASSISTANT_PATH = "/_synapse/client/telemat"

/** The most messages summed up. */
internal const val MAX_CATCH_UP = 500
private const val PAGE_WAIT_SECONDS = 20

private val LINK = Regex("https?:\\S+")
private val LETTERS = Regex("\\p{L}{2}")

/** Whether there's anything to translate in it, besides links, numbers and emoji. */
internal fun isTranslatable(text: String): Boolean = LETTERS.containsMatchIn(text.replace(LINK, ""))

/** The translation of a message, as long as its text is still the [source]. */
sealed interface Translation {
    val source: String

    data class Loading(override val source: String) : Translation
    data class Done(override val source: String, val text: String) : Translation
    data class Failed(override val source: String) : Translation
}

/** The summary of what the user missed. */
sealed interface CatchUp {
    data object Loading : CatchUp
    data object NoText : CatchUp
    data object Failed : CatchUp

    /** @param since when the first of the messages was sent, or null when there are more than were summed up. */
    data class Done(val text: String, val count: Int, val since: Long?) : CatchUp
}

/** The summary of a call, asked for on its transcript. */
sealed interface CallSummary {
    data object Loading : CallSummary
    data object Failed : CallSummary
    data class Done(val text: String) : CallSummary
}

/** The languages the server's assistant knows, empty when it has none; the same in every chat, so asked only once. */
@SingleIn(SessionScope::class)
@Inject
class AssistantLanguages {
    val languages = MutableStateFlow<List<String>>(emptyList())
}

/**
 * Translates messages and sums up what was missed, with the language model on the homeserver, when it has one. In an
 * encrypted chat it's asked first, as the server works on the text unencrypted.
 */
@SingleIn(RoomScope::class)
@Inject
class Assistant(
    private val sessionId: SessionId,
    private val sessionStore: SessionStore,
    private val dispatchers: CoroutineDispatchers,
    private val homeserverTokens: HomeserverTokens,
    private val room: JoinedRoom,
    private val client: MatrixClient,
    assistantLanguages: AssistantLanguages,
    okHttpClient: OkHttpClient,
) {
    // Many messages on a busy GPU take a while.
    private val httpClient = okHttpClient.newBuilder().readTimeout(2, TimeUnit.MINUTES).build()
    private val scope = client.sessionCoroutineScope
    private val languages = assistantLanguages.languages

    private val _translations = MutableStateFlow<Map<EventId, Translation>>(emptyMap())
    val translations: StateFlow<Map<EventId, Translation>> = _translations.asStateFlow()

    private val _catchUp = MutableStateFlow<CatchUp?>(null)
    val catchUp: StateFlow<CatchUp?> = _catchUp.asStateFlow()
    private var catchingUp: Job? = null

    private val pendingConsent = MutableStateFlow<(() -> Unit)?>(null)

    /** What waits for the user to let the server read an encrypted chat's messages. */
    val pendingConsentFlow: StateFlow<(() -> Unit)?> = pendingConsent.asStateFlow()

    /** Whether to offer it: the server can, and the user didn't turn it off. */
    val isOffered: Flow<Boolean> = combine(languages, client.telemat.settings.flow) { languages, settings ->
        isOffered(languages, settings)
    }

    fun isOfferedNow(): Boolean = isOffered(languages.value, client.telemat.settings.flow.value)

    private fun isOffered(languages: List<String>, settings: AccountSettingsValues) = languages.isNotEmpty() && settings.serverAssistant != false

    /** Asks the server what it can do, once; again for as long as it can't be reached. */
    suspend fun load() {
        var wait = 2.seconds
        while (languages.value.isEmpty()) {
            val failure = runCatchingExceptions { request("assistant", null) }
                .onSuccess { answer -> languages.value = answer.optJSONArray("languages").strings() }
                .exceptionOrNull()
            Timber.d(failure, "Asked what the server's assistant can do")
            // It answered, if only that it has none.
            if (failure == null || failure is IllegalStateException || failure is JSONException) return
            delay(wait)
            wait = (wait * 2).coerceAtMost(1.minutes)
        }
    }

    fun translate(eventId: EventId, text: String) = withConsent {
        _translations.update { it + (eventId to Translation.Loading(text)) }
        scope.launch {
            val result = runCatchingExceptions {
                request("translate", JSONObject().put("text", text).put("to", language())).getString("text")
            }.onFailure { Timber.w(it, "Failed to translate a message") }
            _translations.update { all ->
                // Hidden or changed meanwhile.
                if (all[eventId] != Translation.Loading(text)) return@update all
                all + (eventId to result.fold({ Translation.Done(text, it) }, { Translation.Failed(text) }))
            }
        }
    }

    fun hideTranslation(eventId: EventId) = _translations.update { it - eventId }

    private val _callSummaries = MutableStateFlow<Map<EventId, CallSummary>>(emptyMap())

    /** Summaries of calls asked for here, only for this user. */
    val callSummaries: StateFlow<Map<EventId, CallSummary>> = _callSummaries.asStateFlow()

    fun sumUpCall(eventId: EventId, lines: List<Pair<String, String>>) = withConsent {
        _callSummaries.update { it + (eventId to CallSummary.Loading) }
        scope.launch {
            val messages = JSONArray(lines.map { (sender, text) -> JSONObject().put("sender", sender).put("text", text) })
            val result = runCatchingExceptions {
                request("summary", JSONObject().put("messages", messages).put("kind", "call").put("to", language())).getString("text")
            }.onFailure { Timber.w(it, "Failed to sum up a call") }
            _callSummaries.update { it + (eventId to result.fold({ text -> CallSummary.Done(text) }, { CallSummary.Failed })) }
        }
    }

    /** Sums up the messages after the read marker. */
    fun startCatchUp() = withConsent {
        catchingUp?.cancel()
        _catchUp.value = CatchUp.Loading
        catchingUp = scope.launch {
            _catchUp.value = runCatchingExceptions { sumUp() }
                .onFailure { Timber.w(it, "Failed to sum up a chat") }
                .getOrDefault(CatchUp.Failed)
        }
    }

    fun closeCatchUp() {
        catchingUp?.cancel()
        _catchUp.value = null
    }

    fun answerConsent(allow: Boolean) {
        val action = pendingConsent.value
        pendingConsent.value = null
        if (!allow || action == null) return
        scope.launch { client.telemat.settings.setServerAssistant(true) }
        action()
    }

    private fun withConsent(action: () -> Unit) {
        if (room.info().isEncrypted != false && client.telemat.settings.flow.value.serverAssistant != true) {
            pendingConsent.value = action
        } else {
            action()
        }
    }

    private suspend fun sumUp(): CatchUp {
        val (missed, hasMore) = missedMessages(room.liveTimeline)
        if (missed.isEmpty()) return CatchUp.NoText
        val messages = JSONArray(missed.map { JSONObject().put("sender", it.sender).put("text", it.text) })
        val answer = request("summary", JSONObject().put("messages", messages).put("to", language()))
        // The server leaves the oldest out when they're too many for the model.
        val count = answer.optInt("count", missed.size)
        return CatchUp.Done(
            text = answer.getString("text"),
            count = count,
            since = missed.first().time.takeUnless { hasMore || count < missed.size },
        )
    }

    private class Missed(val sender: String, val text: String, val time: Long)

    /** The messages with text after the read marker, the oldest first, and whether there are older ones still. */
    private suspend fun missedMessages(timeline: Timeline): Pair<List<Missed>, Boolean> {
        val marker = withTimeoutOrNull(PAGE_WAIT_SECONDS.seconds) { timeline.fullyReadEventIdFlow.first() }
        while (true) {
            val events = timeline.timelineItems.first().mapNotNull { (it as? MatrixTimelineItem.Event)?.event }
            val markerIndex = events.indexOfLast { it.eventId == marker }
            val after = events.drop(markerIndex + 1).filter { it.content is MessageContent }
            val hasOlder = markerIndex < 0 && timeline.backwardPaginationStatus.value.hasMoreToLoad
            if (hasOlder && after.size < MAX_CATCH_UP) {
                if (timeline.backwardPaginationStatus.value.isPaginating) {
                    timeline.backwardPaginationStatus.first { !it.isPaginating }
                    continue
                }
                val before = events.size
                timeline.paginate(Timeline.PaginationDirection.BACKWARDS).getOrThrow()
                // The items come a moment after.
                withTimeoutOrNull(5.seconds) {
                    timeline.timelineItems.first { items -> items.count { it is MatrixTimelineItem.Event } > before }
                }
                continue
            }
            val missed = after.takeLast(MAX_CATCH_UP).mapNotNull { event ->
                val message = event.content as MessageContent
                val text = when (val type = message.type) {
                    is MessageTypeWithAttachment -> type.caption
                    else -> message.body
                }?.trim()
                if (text.isNullOrEmpty()) return@mapNotNull null
                Missed(sender = event.senderProfile.getDisplayName() ?: event.sender.value, text = text, time = event.timestamp)
            }
            return missed to (hasOlder || after.size > MAX_CATCH_UP)
        }
    }

    /** The language picked, or the app's, if the server knows it. */
    private suspend fun language(): String {
        val picked = client.telemat.settings.load().assistantLanguage
        return listOf(picked, Locale.getDefault().language).firstOrNull { it in languages.value } ?: "en"
    }

    private suspend fun request(path: String, json: JSONObject?): JSONObject {
        val session = sessionStore.getSession(sessionId.value) ?: error("No session")
        val (code, body) = homeserverTokens.withAccessToken(sessionId) { token ->
            withContext(dispatchers.io) {
                val request = Request.Builder()
                    .url("${session.homeserverUrl.trimEnd('/')}$ASSISTANT_PATH/$path")
                    .header("Authorization", "Bearer $token")
                    .apply { if (json != null) post(json.toString().toRequestBody("application/json".toMediaType())) }
                    .build()
                httpClient.newCall(request).execute().use { response -> response.code to response.body.string() }
            }
        }
        check(code in 200..299) { "The server answered $code" }
        return JSONObject(body)
    }
}

private fun JSONArray?.strings(): List<String> = this?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
