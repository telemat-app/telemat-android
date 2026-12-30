/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package io.element.android.features.messages.impl.chatsearch

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Tab
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.dateformatter.api.toHumanReadableDuration
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.SearchField
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.launch
import timber.log.Timber

@Composable
fun ChatSearchView(
    state: ChatSearchState,
    onBackClick: () -> Unit,
    onItemClick: (FoundItem) -> Unit,
    onShowInChat: (EventId) -> Unit,
    findDay: suspend (day: Long) -> EventId?,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var hasFocused by rememberSaveable { mutableStateOf(false) }
    var isPickingDay by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        // Only when it's opened, not on the way back from what was found.
        if (!hasFocused) focusRequester.requestFocus()
        hasFocused = true
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = { BackButton(onClick = onBackClick) },
                title = {
                    SearchField(
                        state = state.query,
                        placeholder = stringResource(R.string.screen_chat_search_placeholder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    )
                },
                actions = {
                    IconButton(onClick = {
                        focusManager.clearFocus()
                        isPickingDay = true
                    }) {
                        Icon(CompoundIcons.Calendar(), contentDescription = stringResource(R.string.screen_chat_search_date))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
        ) {
            KindTabs(
                selected = state.kind,
                onSelect = {
                    focusManager.clearFocus()
                    state.eventSink(ChatSearchState.Event.SelectKind(it))
                },
            )
            if (state.upTo != null) {
                DayRow(
                    text = state.upToText.orEmpty(),
                    findDay = { findDay(state.upTo) },
                    onShowInChat = onShowInChat,
                    onClear = { state.eventSink(ChatSearchState.Event.SelectDay(null)) },
                )
            }
            FoundItems(
                state = state,
                onItemClick = {
                    focusManager.clearFocus()
                    onItemClick(it)
                },
                onShowInChat = onShowInChat,
            )
        }
    }

    if (isPickingDay) {
        DayPicker(
            initial = state.upTo,
            onPick = {
                isPickingDay = false
                state.eventSink(ChatSearchState.Event.SelectDay(it))
            },
            onDismiss = { isPickingDay = false },
        )
    }
}

@Composable
private fun KindTabs(selected: SearchKind, onSelect: (SearchKind) -> Unit) {
    SecondaryScrollableTabRow(
        selectedTabIndex = selected.ordinal,
        edgePadding = 8.dp,
        containerColor = Color.Transparent,
    ) {
        SearchKind.entries.forEach { kind ->
            Tab(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                selectedContentColor = ElementTheme.colors.textPrimary,
                unselectedContentColor = ElementTheme.colors.textSecondary,
                text = { Text(stringResource(kind.title()), style = ElementTheme.typography.fontBodyMdMedium, color = Color.Unspecified) },
            )
        }
    }
}

private fun SearchKind.title(): Int = when (this) {
    SearchKind.Text -> R.string.screen_chat_search_messages
    SearchKind.Media -> R.string.screen_chat_search_media
    SearchKind.Video -> R.string.screen_chat_search_videos
    SearchKind.File -> R.string.screen_chat_search_files
    SearchKind.Link -> R.string.screen_chat_search_links
    SearchKind.Music -> R.string.screen_chat_search_music
    SearchKind.Voice -> R.string.screen_chat_search_voice
}

/** The day results go back from, and the way to it in the chat. */
@Composable
private fun DayRow(
    text: String,
    findDay: suspend () -> EventId?,
    onShowInChat: (EventId) -> Unit,
    onClear: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val notFound = stringResource(R.string.screen_chat_search_no_day)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.screen_chat_search_up_to, text),
            style = ElementTheme.typography.fontBodyMdRegular,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            text = stringResource(R.string.screen_chat_search_open_day),
            onClick = {
                scope.launch {
                    val eventId = runCatching { findDay() }.onFailure { Timber.w(it, "Failed to find the day in the chat") }.getOrNull()
                    if (eventId != null) onShowInChat(eventId) else Toast.makeText(context, notFound, Toast.LENGTH_SHORT).show()
                }
            },
        )
        IconButton(onClick = onClear) {
            Icon(CompoundIcons.Close(), contentDescription = stringResource(R.string.screen_chat_search_any_date))
        }
    }
}

@Composable
private fun DayPicker(initial: Long?, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val dateState = rememberDatePickerState(
        initialSelectedDateMillis = initial,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) =
                utcTimeMillis <= System.currentTimeMillis() + java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis())
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                text = stringResource(CommonStrings.action_ok),
                enabled = dateState.selectedDateMillis != null,
                onClick = { dateState.selectedDateMillis?.let(onPick) },
            )
        },
        dismissButton = { TextButton(text = stringResource(CommonStrings.action_cancel), onClick = onDismiss) },
    ) {
        DatePicker(state = dateState)
    }
}

@Composable
private fun FoundItems(
    state: ChatSearchState,
    onItemClick: (FoundItem) -> Unit,
    onShowInChat: (EventId) -> Unit,
) {
    val isGrid = state.kind == SearchKind.Media || state.kind == SearchKind.Video
    // Each category starts at its top.
    val gridState = remember(state.kind, state.upTo) { LazyGridState() }
    LoadMoreAtEnd(gridState, state)
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (isGrid) GRID_COLUMNS else 1),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(if (isGrid) 2.dp else 0.dp),
    ) {
        itemsIndexed(
            items = state.rows,
            span = { _, row -> GridItemSpan(if (row is ChatSearchState.Row.Month) maxLineSpan else 1) },
            contentType = { _, row -> row::class },
        ) { _, row ->
            when (row) {
                is ChatSearchState.Row.Month -> Text(
                    text = row.text,
                    style = ElementTheme.typography.fontBodyMdMedium,
                    color = ElementTheme.colors.textSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                )
                is ChatSearchState.Row.Item -> {
                    val item = row.item
                    val content = item.content
                    val clickable = Modifier.combinedClickable(
                        onClick = { onItemClick(item) },
                        onLongClickLabel = stringResource(CommonStrings.action_view_in_timeline),
                        onLongClick = { onShowInChat(item.eventId) },
                    )
                    val words = state.query.text.toString()
                    when (content) {
                        is FoundContent.Text -> MessageRow(item, content, row.date, words, clickable)
                        is FoundContent.Link -> LinkRow(item, content, row.date, words, clickable, onShowInChat)
                        is FoundContent.Attachment ->
                            if (isGrid) MediaTile(content, clickable) else AttachmentRow(item, content, row.date, words, clickable, onShowInChat)
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    state.hasFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(R.string.screen_chat_search_failed), color = ElementTheme.colors.textSecondary, textAlign = TextAlign.Center)
                        TextButton(
                            text = stringResource(CommonStrings.action_retry),
                            onClick = { state.eventSink(ChatSearchState.Event.Retry) },
                        )
                    }
                    state.isLoading || state.hasMore -> CircularProgressIndicator()
                    state.rows.isEmpty() -> Text(
                        text = stringResource(R.string.screen_chat_search_nothing),
                        color = ElementTheme.colors.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadMoreAtEnd(gridState: LazyGridState, state: ChatSearchState) {
    LaunchedEffect(gridState, state.rows, state.hasMore, state.isLoading) {
        if (!state.hasMore || state.isLoading) return@LaunchedEffect
        snapshotFlow {
            val info = gridState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - LOAD_AHEAD
        }.collect { isNearEnd -> if (isNearEnd) state.eventSink(ChatSearchState.Event.LoadMore) }
    }
}

@Composable
private fun MessageRow(item: FoundItem, content: FoundContent.Text, date: String, words: String, modifier: Modifier) {
    ItemRow(
        modifier = modifier,
        leading = {
            Avatar(
                avatarData = AvatarData(item.sender.id.value, item.sender.name, item.sender.avatarUrl, AvatarSize.UserListItem),
                avatarType = AvatarType.User,
            )
        },
        title = AnnotatedString(item.sender.shownName()),
        date = date,
        text = highlighted(content.text, words),
    )
}

@Composable
private fun LinkRow(
    item: FoundItem,
    content: FoundContent.Link,
    date: String,
    words: String,
    modifier: Modifier,
    onShowInChat: (EventId) -> Unit,
) {
    val shownUrl = content.url.substringAfter("://").removePrefix("www.").removeSuffix("/")
    ItemRow(
        modifier = modifier,
        leading = {
            if (content.image != null) Thumbnail(content.image) else IconTile(CompoundIcons.Link())
        },
        title = highlighted(content.title ?: shownUrl.substringBefore("/"), words),
        date = date,
        text = highlighted(content.description ?: content.text.takeIf { it.trim() != content.url } ?: "", words),
        detail = highlighted(shownUrl, words, ElementTheme.colors.textLinkExternal),
        onShowInChat = { onShowInChat(item.eventId) },
    )
}

@Composable
private fun AttachmentRow(
    item: FoundItem,
    content: FoundContent.Attachment,
    date: String,
    words: String,
    modifier: Modifier,
    onShowInChat: (EventId) -> Unit,
) {
    val context = LocalContext.current
    val isRecording = content.type == FoundContent.Attachment.Type.VoiceMessage || content.type == FoundContent.Attachment.Type.VideoMessage
    val size = content.size?.let { Formatter.formatShortFileSize(context, it) }
    ItemRow(
        modifier = modifier,
        leading = {
            when (content.type) {
                FoundContent.Attachment.Type.VideoMessage -> Thumbnail(content.thumbnail ?: content.source, RoundedCornerShape(50))
                FoundContent.Attachment.Type.VoiceMessage -> IconTile(CompoundIcons.MicOn())
                FoundContent.Attachment.Type.Audio -> IconTile(CompoundIcons.Audio())
                FoundContent.Attachment.Type.Image,
                FoundContent.Attachment.Type.Gif,
                FoundContent.Attachment.Type.Video,
                FoundContent.Attachment.Type.File ->
                    if (content.thumbnail != null) Thumbnail(content.thumbnail) else IconTile(CompoundIcons.Document())
            }
        },
        title = if (isRecording) AnnotatedString(item.sender.shownName()) else highlighted(content.filename, words),
        date = date,
        text = highlighted(content.caption.orEmpty(), words),
        detail = AnnotatedString(
            listOfNotNull(
                content.durationMs?.toHumanReadableDuration(),
                size.takeIf { !isRecording },
                item.sender.shownName().takeIf { !isRecording },
            ).joinToString(" · ")
        ),
        onShowInChat = { onShowInChat(item.eventId) },
    )
}

@Composable
private fun ItemRow(
    leading: @Composable () -> Unit,
    title: AnnotatedString,
    date: String,
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    detail: AnnotatedString = AnnotatedString(""),
    onShowInChat: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = if (onShowInChat == null) 16.dp else 4.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = ElementTheme.typography.fontBodyLgMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = date,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            if (text.isNotBlank()) {
                Text(
                    text = text,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onShowInChat != null) {
            IconButton(onClick = onShowInChat) {
                Icon(
                    CompoundIcons.Chat(),
                    contentDescription = stringResource(CommonStrings.action_view_in_timeline),
                    tint = ElementTheme.colors.iconSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MediaTile(content: FoundContent.Attachment, modifier: Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(ElementTheme.colors.bgSubtleSecondary),
    ) {
        // The server makes the thumbnail when the message has none, which it can't of a video.
        val isPicture = content.type == FoundContent.Attachment.Type.Image
        val source = content.thumbnail ?: content.source.takeIf { isPicture }
        if (source != null) {
            AsyncImage(
                model = MediaRequestData(source, MediaRequestData.Kind.Thumbnail(TILE_SIZE)),
                contentDescription = content.caption ?: content.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                CompoundIcons.VideoCall(),
                contentDescription = content.filename,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        val label = when (content.type) {
            FoundContent.Attachment.Type.Gif -> "GIF"
            FoundContent.Attachment.Type.Video -> content.durationMs?.toHumanReadableDuration() ?: "▶"
            else -> null
        }
        if (label != null) {
            Text(
                text = label,
                style = ElementTheme.typography.fontBodyXsMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Thumbnail(source: MediaSource, shape: RoundedCornerShape = RoundedCornerShape(8.dp)) {
    AsyncImage(
        model = MediaRequestData(source, MediaRequestData.Kind.Thumbnail(LEADING_THUMBNAIL_SIZE)),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(ElementTheme.colors.bgSubtleSecondary),
    )
}

@Composable
private fun IconTile(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(ElementTheme.colors.bgSubtleSecondary, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = ElementTheme.colors.iconSecondary)
    }
}

private fun FoundSender.shownName(): String = name?.takeIf { it.isNotBlank() } ?: id.extractedDisplayName

/** A part of a text around the first of the words, with all of them marked. */
@Composable
private fun highlighted(text: String, words: String, color: Color = Color.Unspecified): AnnotatedString {
    val hitColor = ElementTheme.colors.textActionAccent
    return remember(text, words, color, hitColor) {
        val flat = text.replace(Regex("""\s+"""), " ").trim()
        val hits = searchWords(words).takeIf { it.isNotEmpty() }
            ?.joinToString("|") { Regex.escape(it) }
            ?.toRegex(RegexOption.IGNORE_CASE)
        val first = hits?.find(flat)?.range?.first ?: 0
        val start = if (first > SNIPPET_LEAD_MAX) flat.indexOf(' ', first - SNIPPET_LEAD) + 1 else 0
        val shown = (if (start > 0) "…" else "") + flat.substring(start).take(SNIPPET_LENGTH)
        buildAnnotatedString {
            withStyle(SpanStyle(color = color)) { append(shown) }
            hits?.findAll(shown)?.forEach {
                addStyle(SpanStyle(color = hitColor, fontWeight = FontWeight.SemiBold), it.range.first, it.range.last + 1)
            }
        }
    }
}

private const val GRID_COLUMNS = 3

/** How many items before the end the next ones are loaded. */
private const val LOAD_AHEAD = 12
private const val TILE_SIZE = 320L
private const val LEADING_THUMBNAIL_SIZE = 120L
private const val SNIPPET_LEAD_MAX = 60
private const val SNIPPET_LEAD = 40
private const val SNIPPET_LENGTH = 300
