/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.scheduled

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.scheduled.ScheduledFile
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrixmedia.api.MediaRequestData

private val TILE_SIZE = 48.dp

/** How many files are shown; the last tile says how many more there are. */
private const val MAX_TILES = 5

/** What a scheduled message shows: its text, or how many files it has. */
fun ScheduledMessage.shownText(): String {
    val body = body
    return when {
        !body.isNullOrEmpty() -> body
        files.isEmpty() -> "Encrypted on another device: its text can only be seen there"
        else -> {
            val noun = when {
                files.all { it.kind == ScheduledFile.Kind.Photo } -> "photo"
                files.all { it.kind == ScheduledFile.Kind.Video } -> "video"
                else -> "file"
            }
            if (files.size == 1) noun.replaceFirstChar(Char::uppercase) else "${files.size} ${noun}s"
        }
    }
}

/** The photos and files of a scheduled message, small. */
@Composable
fun ScheduledFiles(files: List<ScheduledFile>, modifier: Modifier = Modifier) {
    if (files.isEmpty()) return
    val shown = if (files.size > MAX_TILES) files.take(MAX_TILES - 1) else files
    // Names are wide: only the first, and how many more there are.
    val tiles = if (shown.any { it.kind == ScheduledFile.Kind.Other }) shown.take(1) else shown
    Row(modifier = modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tiles.forEach { FileTile(it) }
        if (files.size > tiles.size) {
            Tile(Modifier.size(TILE_SIZE)) { TileText("+${files.size - tiles.size}") }
        }
    }
}

@Composable
private fun FileTile(file: ScheduledFile) {
    if (file.kind == ScheduledFile.Kind.Other) {
        Tile(Modifier.height(TILE_SIZE).widthIn(max = 200.dp)) { TileText(file.name, Modifier.padding(horizontal = 12.dp)) }
        return
    }
    Tile(Modifier.size(TILE_SIZE)) {
        file.preview?.let {
            AsyncImage(
                model = MediaRequestData(it, MediaRequestData.Kind.Content),
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (file.kind == ScheduledFile.Kind.Video) {
            Icon(
                imageVector = CompoundIcons.PlaySolid(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(4.dp)
                    .size(16.dp),
            )
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(ElementTheme.colors.bgSubtleSecondary),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun TileText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
