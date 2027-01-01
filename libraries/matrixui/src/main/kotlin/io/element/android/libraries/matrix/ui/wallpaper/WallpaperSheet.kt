/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.api.telemat.WallpaperStrength
import io.element.android.libraries.matrix.api.telemat.holidayOrnament
import kotlinx.coroutines.launch

private const val COLUMNS = 3
private val CORNERS = RoundedCornerShape(12.dp)

/** Chooses the ornament behind the messages of all chats or, with [chats], of one or of those with a person. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperSheet(
    settings: AccountSettings,
    chats: List<RoomId>?,
    onDismiss: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val roomId = chats?.first()
    val values by settings.flow.collectAsState()
    var hasFailed by remember { mutableStateOf(false) }
    val wallpaper = values.wallpaper
    val hour = rememberHour()
    val groups = rememberOrnaments(maxAge = WHILE_CHOOSING)
    val selected = if (roomId == null) wallpaper.id ?: NONE else values.chatWallpapers[roomId]

    fun save(work: suspend () -> Result<Unit>) {
        coroutineScope.launch { hasFailed = work().isFailure }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text = when (chats?.size) {
                    null -> "Chat background"
                    1 -> "Background of this chat"
                    else -> "Background of your chats with them"
                },
                style = ElementTheme.typography.fontHeadingSmMedium,
            )
            Text(
                text = when {
                    hasFailed -> "Couldn't save it. Check your connection and try again."
                    roomId == null -> "On all your devices. A chat can have its own: Background in its menu."
                    else -> "Nobody else sees it."
                },
                style = ElementTheme.typography.fontBodyMdRegular,
                color = if (hasFailed) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textSecondary,
            )
        }
        if (roomId == null) {
            Row(modifier = Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WallpaperStrength.entries.forEach { strength ->
                    FilterChip(
                        selected = strength == wallpaper.strength,
                        onClick = { save { settings.setWallpaper(wallpaper.copy(strength = strength)) } },
                        label = { Text(strength.name) },
                    )
                }
            }
            ListItem(
                content = { Text("Change every hour") },
                supportingContent = {
                    val now = groups.ornament(wallpaper.current(hour, groups)).takeIf { wallpaper.hourly }
                    Text(if (now == null) "To the next one of the same group" else "Now: ${now.title}")
                },
                trailingContent = ListItemContent.Switch(checked = wallpaper.hourly),
                onClick = { save { settings.setWallpaper(wallpaper.copy(hourly = !wallpaper.hourly)) } },
            )
            val holiday = groups.ornament(holidayOrnament(hour.toLocalDate()))
            ListItem(
                content = { Text("Change for holidays") },
                supportingContent = {
                    Text(if (wallpaper.holidays && holiday != null) "Today: ${holiday.title}" else "For a few days around each one, then back to yours")
                },
                trailingContent = ListItemContent.Switch(checked = wallpaper.holidays),
                onClick = { save { settings.setWallpaper(wallpaper.copy(holidays = !wallpaper.holidays)) } },
            )
        }

        @Composable
        fun choice(id: String?, title: String, about: String, ornament: Ornament?, modifier: Modifier) = Choice(
            title = title,
            about = about,
            ornament = ornament,
            strength = wallpaper.strength,
            isSelected = selected == id,
            onClick = {
                save { if (chats == null) settings.setWallpaper(wallpaper.copy(id = id, since = hour.hourSince1970())) else settings.setChatWallpaper(chats, id) }
            },
            modifier = modifier,
        )
        ChoiceRow {
            if (roomId != null) choice(null, "As in all chats", "What's chosen in Settings", null, Modifier.weight(1f))
            choice(NONE, "Plain", "No background", null, Modifier.weight(1f))
            repeat(if (roomId == null) COLUMNS - 1 else COLUMNS - 2) { Spacer(modifier = Modifier.weight(1f)) }
        }
        groups.forEach { group ->
            Text(
                text = group.title,
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(start = 16.dp, top = 20.dp, bottom = 4.dp)
                    .semantics { heading() },
            )
            group.ornaments.chunked(COLUMNS).forEach { row ->
                ChoiceRow {
                    row.forEach { choice(it.id, it.title, it.about, it, Modifier.weight(1f)) }
                    repeat(COLUMNS - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
        }
        Spacer(modifier = Modifier.padding(12.dp))
    }
}

/** A plain background, where there would be one otherwise. */
private const val NONE = "none"

@Composable
private fun ChoiceRow(content: @Composable RowScope.() -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

@Composable
private fun Choice(
    title: String,
    about: String,
    ornament: Ornament?,
    strength: WallpaperStrength,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "$title. $about" },
    ) {
        val border = if (isSelected) BorderStroke(3.dp, ElementTheme.colors.bgAccentRest) else BorderStroke(1.dp, ElementTheme.colors.borderInteractiveSecondary)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CORNERS)
                .background(ElementTheme.colors.bgCanvasDefault)
                .border(border, CORNERS),
        ) {
            if (ornament != null) {
                OrnamentLayer(ornament = ornament, strength = strength, zoom = 0.7f, modifier = Modifier.padding(border.width))
            }
        }
        Text(
            text = title,
            style = ElementTheme.typography.fontBodySmMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        )
    }
}
