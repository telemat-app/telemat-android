/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.chatsearch

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import timber.log.Timber
import java.util.Calendar
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

data class ChatSearchState(
    val query: TextFieldState,
    val kind: SearchKind,
    /** The day results go back from, as a date picker has it: its midnight UTC. */
    val upTo: Long?,
    val upToText: String?,
    val rows: ImmutableList<Row>,
    val isLoading: Boolean,
    val hasMore: Boolean,
    val hasFailed: Boolean,
    val eventSink: (Event) -> Unit,
) {
    sealed interface Row {
        data class Month(val text: String) : Row
        data class Item(val item: FoundItem, val date: String) : Row
    }

    sealed interface Event {
        data class SelectKind(val kind: SearchKind) : Event
        data class SelectDay(val day: Long?) : Event
        data object LoadMore : Event
        data object Retry : Event
    }
}

@Inject
class ChatSearchPresenter(
    private val chatSearch: ChatSearch,
    private val dateFormatter: DateFormatter,
) : Presenter<ChatSearchState> {
    @Composable
    override fun present(): ChatSearchState {
        val query = rememberTextFieldState()
        var kind by rememberSaveable { mutableStateOf(SearchKind.Text) }
        var upTo by rememberSaveable { mutableStateOf<Long?>(null) }
        var attempt by remember { mutableIntStateOf(0) }
        var isMoreWanted by remember { mutableStateOf(false) }

        var rows by remember { mutableStateOf<ImmutableList<ChatSearchState.Row>>(persistentListOf()) }
        var isLoading by remember { mutableStateOf(true) }
        var hasMore by remember { mutableStateOf(false) }
        var hasFailed by remember { mutableStateOf(false) }

        val words = query.text.toString().trim()
        var lastWords by remember { mutableStateOf(words) }
        LaunchedEffect(kind, words, upTo, attempt) {
            isLoading = true
            hasFailed = false
            hasMore = false
            isMoreWanted = false
            if (words != lastWords) {
                // Still typing, with the last results shown meanwhile.
                delay(TYPING_PAUSE)
                lastWords = words
            } else {
                rows = persistentListOf()
            }
            val found = mutableListOf<FoundItem>()
            chatSearch.search(SearchParams(kind, words, upTo?.let { startOfDay(it, daysLater = 1) })).use { results ->
                try {
                    do {
                        isLoading = true
                        val page = results.next()
                        found += page.items
                        rows = found.toRows()
                        hasMore = page.hasMore
                        isLoading = false
                        if (hasMore) snapshotFlow { isMoreWanted }.first { it }
                        isMoreWanted = false
                    } while (hasMore)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Failed to search the chat")
                    rows = found.toRows()
                    isLoading = false
                    hasMore = false
                    hasFailed = true
                }
            }
        }

        return ChatSearchState(
            query = query,
            kind = kind,
            upTo = upTo,
            upToText = upTo?.let { dateFormatter.format(startOfDay(it), DateFormatterMode.Day) },
            rows = rows,
            isLoading = isLoading,
            hasMore = hasMore,
            hasFailed = hasFailed,
            eventSink = { event ->
                when (event) {
                    is ChatSearchState.Event.SelectKind -> kind = event.kind
                    is ChatSearchState.Event.SelectDay -> upTo = event.day
                    ChatSearchState.Event.LoadMore -> isMoreWanted = true
                    ChatSearchState.Event.Retry -> attempt++
                }
            },
        )
    }

    /** Where in the chat a day starts: its first message, or the first one after it. */
    suspend fun firstEventOf(day: Long): EventId? = chatSearch.firstEventFrom(startOfDay(day))

    private fun List<FoundItem>.toRows(): ImmutableList<ChatSearchState.Row> {
        val calendar = Calendar.getInstance()
        var lastMonth: Int? = null
        return flatMap { item ->
            calendar.timeInMillis = item.timestamp
            val month = calendar.get(Calendar.YEAR) * 12 + calendar.get(Calendar.MONTH)
            val row = ChatSearchState.Row.Item(item, dateFormatter.format(item.timestamp, DateFormatterMode.TimeOrDate, useRelative = true))
            if (month == lastMonth) {
                listOf(row)
            } else {
                lastMonth = month
                listOf(ChatSearchState.Row.Month(dateFormatter.format(item.timestamp, DateFormatterMode.Month)), row)
            }
        }.toImmutableList()
    }

    /** When a date picker's day, its midnight UTC, starts where the user is. */
    private fun startOfDay(day: Long, daysLater: Int = 0): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = day }
        return Calendar.getInstance().apply {
            clear()
            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH) + daysLater)
        }.timeInMillis
    }

    private companion object {
        val TYPING_PAUSE = 300.milliseconds
    }
}
