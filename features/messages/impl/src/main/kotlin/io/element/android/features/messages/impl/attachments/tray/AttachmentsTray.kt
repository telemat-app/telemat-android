/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.attachments.preview.isImageAttachment
import io.element.android.features.messages.impl.attachments.preview.resolvedImageMimeType
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.aPdfMediaInfo
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TILE_SIZE = 72.dp

/** About how high the tray is with something in it. */
internal val ATTACHMENTS_TRAY_HEIGHT = 130.dp

/** What's attached in the message box, above the text, and what's being prepared to be sent. */
@Composable
internal fun AttachmentsTray(
    items: ImmutableList<AttachedMedia>,
    preparing: ImmutableList<AttachedMedia>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRemoveAll: () -> Unit,
    onCancelSending: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (preparing.isNotEmpty()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = "Preparing ${preparing.counted()}…",
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp),
            )
            TrayAction("Cancel", onCancelSending)
        }
    }
    if (items.isNotEmpty()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(1.dp, ElementTheme.colors.borderInteractiveSecondary, RoundedCornerShape(12.dp)),
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${items.counted()} attached",
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                )
                if (items.size > 1) TrayAction("Remove all", onRemoveAll)
            }
            val listState = rememberLazyListState()
            var shownCount by remember { mutableIntStateOf(items.size) }
            LaunchedEffect(items.size) {
                // What was just attached.
                if (items.size > shownCount) listState.animateScrollToItem(items.lastIndex)
                shownCount = items.size
            }
            LazyRow(
                // Fixed, as the message box asks for the height before it's laid out, which a lazy row can't tell.
                modifier = Modifier.height(TILE_SIZE + 12.dp),
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    AttachedTile(
                        item = item,
                        onClick = { onOpen(item.id) },
                        onRemove = { onRemove(item.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrayAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmMedium,
        color = ElementTheme.colors.textActionAccent,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun AttachedTile(
    item: AttachedMedia,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val localMedia = item.media.localMedia
    val info = localMedia.info
    Box(
        modifier = modifier
            .height(TILE_SIZE)
            .clip(RoundedCornerShape(8.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .clickable(onClickLabel = "Open ${info.filename}", onClick = onClick),
    ) {
        when {
            info.isShownImage() -> AsyncImage(
                model = localMedia.uri,
                contentDescription = info.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(TILE_SIZE),
            )
            info.mimeType.isMimeTypeVideo() -> VideoTile(localMedia)
            else -> FileTile(info)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(32.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRemove)
                .padding(start = 8.dp, top = 4.dp, end = 4.dp, bottom = 8.dp)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CompoundIcons.Close(),
                contentDescription = "Remove ${info.filename}",
                tint = Color.White,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun VideoTile(localMedia: LocalMedia) {
    val context = LocalContext.current
    val frame by produceState<Bitmap?>(null, localMedia.uri) {
        value = withContext(Dispatchers.IO) { videoFrame(context, localMedia) }
    }
    Box(Modifier.size(TILE_SIZE)) {
        frame?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = localMedia.info.filename,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Icon(
            imageVector = CompoundIcons.VideoCallSolid(),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp)
                .size(16.dp),
        )
    }
}

@Composable
private fun FileTile(info: MediaInfo) {
    Row(
        modifier = Modifier
            .width(200.dp)
            .height(TILE_SIZE)
            .padding(start = 12.dp, end = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = CompoundIcons.Attachment(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
            modifier = Modifier.size(20.dp),
        )
        Column {
            Text(
                text = info.filename,
                style = ElementTheme.typography.fontBodySmMedium,
                color = ElementTheme.colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                text = info.formattedFileSize,
                style = ElementTheme.typography.fontBodyXsRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
    }
}

private fun List<AttachedMedia>.counted(): String {
    val noun = if (all { it.media.localMedia.info.isImageAttachment() }) "image" else "file"
    return if (size == 1) "1 $noun" else "$size ${noun}s"
}

private fun MediaInfo.isShownImage() = isImageAttachment() && resolvedImageMimeType() != MimeTypes.Svg

private fun videoFrame(context: Context, localMedia: LocalMedia): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && localMedia.uri.scheme == ContentResolver.SCHEME_CONTENT) {
        context.contentResolver.loadThumbnail(localMedia.uri, Size(320, 320), null)
    } else {
        null
    }
}.getOrNull() ?: runCatching {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, localMedia.uri)
        retriever.frameAtTime
    } finally {
        retriever.release()
    }
}.getOrNull()

@PreviewsDayNight
@Composable
internal fun AttachmentsTrayPreview() = ElementPreview {
    fun attached(info: MediaInfo) = AttachedMedia(Attachment.Media(LocalMedia(android.net.Uri.EMPTY, info)))
    Column {
        AttachmentsTray(
            items = persistentListOf(attached(anImageMediaInfo()), attached(aPdfMediaInfo())),
            preparing = persistentListOf(attached(anImageMediaInfo())),
            onOpen = {},
            onRemove = {},
            onRemoveAll = {},
            onCancelSending = {},
        )
    }
}
