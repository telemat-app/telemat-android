/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

// How many of the most recent photos and videos the grid shows: older ones are in the gallery.
private const val RECENT_MEDIA_COUNT = 120

internal data class RecentMedia(val uri: Uri, val isVideo: Boolean)

/**
 * The most recent photos and videos of the device, like the top of Telegram's attachment menu: a camera tile first,
 * then a tap on an item shows it large, and one on its circle selects it, numbered in the order they'll be sent; [onSend] puts
 * them in the message box. Without the permission to read the photos, a button asks for it.
 */
@Composable
internal fun RecentMediaGrid(
    onCameraClick: () -> Unit,
    onSend: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    // Access to only some photos, which Android 14 lets the user choose, is enough: the grid shows those.
    fun hasAccess() = permissions.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var hasPermission by remember { mutableStateOf(hasAccess()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = hasAccess()
    }
    val media by produceState(emptyList<RecentMedia>(), hasPermission) {
        if (hasPermission) value = queryRecentMedia(context)
    }
    var selected by remember { mutableStateOf(emptyList<Uri>()) }
    var previewed by remember { mutableStateOf<Int?>(null) }
    fun toggle(item: RecentMedia) {
        selected = if (item.uri in selected) selected - item.uri else selected + item.uri
    }
    previewed?.let { index ->
        RecentMediaPreview(
            media = media,
            initialIndex = index,
            selected = selected,
            onToggle = ::toggle,
            onSend = { onSend(selected) },
            onDismiss = { previewed = null },
        )
    }

    Column(modifier = modifier) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "camera") {
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(ElementTheme.colors.bgSubtleSecondary)
                        .clickable(onClick = onCameraClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(CompoundIcons.TakePhoto(), contentDescription = stringResource(R.string.screen_room_attachment_source_camera_photo), modifier = Modifier.size(36.dp))
                }
            }
            if (!hasPermission) {
                item(key = "permission", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) {
                    Box(modifier = Modifier.aspectRatio(2f).padding(8.dp), contentAlignment = Alignment.Center) {
                        Button(
                            text = stringResource(R.string.screen_room_attachment_allow_photos),
                            onClick = { permissionLauncher.launch(permissions) },
                        )
                    }
                }
            }
            items(media, key = { it.uri.toString() }) { item ->
                val index = selected.indexOf(item.uri)
                MediaTile(
                    item = item,
                    selectionNumber = index.takeIf { it >= 0 }?.plus(1),
                    onClick = { previewed = media.indexOf(item) },
                    onToggle = { toggle(item) },
                )
            }
        }
        if (selected.isNotEmpty()) {
            Button(
                text = stringResource(R.string.screen_room_attachment_send_selected, selected.size),
                onClick = { onSend(selected) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun MediaTile(
    item: RecentMedia,
    selectionNumber: Int?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val thumbnail by produceState<Bitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) { loadThumbnail(context, item) }
    }
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .clickable(onClick = onClick),
    ) {
        thumbnail?.let {
            Image(bitmap = it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (item.isVideo) {
            Icon(
                imageVector = CompoundIcons.VideoCallSolid(),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(18.dp),
            )
        }
        SelectionCircle(selectionNumber, circleSize = 24.dp, onClick = onToggle, modifier = Modifier.align(Alignment.TopEnd))
    }
}

/** Telegram's selection circle: empty, or the item's number once selected. */
@Composable
internal fun SelectionNumber(number: Int?, circleSize: Dp) {
    Box(
        modifier = Modifier
            .size(circleSize)
            .then(
                if (number != null) {
                    Modifier.background(ElementTheme.colors.iconAccentPrimary, CircleShape)
                } else {
                    Modifier.border(2.dp, Color.White, CircleShape).background(Color.Black.copy(alpha = 0.2f), CircleShape)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (number != null) {
            Text(text = number.toString(), color = Color.White, style = ElementTheme.typography.fontBodySmMedium)
        }
    }
}

private suspend fun queryRecentMedia(context: Context): List<RecentMedia> = withContext(Dispatchers.IO) {
    runCatching {
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE)
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
        val args = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
        )
        context.contentResolver.query(collection, projection, selection, args, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val typeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            buildList {
                while (cursor.moveToNext() && size < RECENT_MEDIA_COUNT) {
                    val id = cursor.getLong(idColumn)
                    val isVideo = cursor.getInt(typeColumn) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    add(RecentMedia(ContentUris.withAppendedId(base, id), isVideo))
                }
            }
        }.orEmpty()
    }.onFailure { Timber.w(it, "Couldn't list the recent photos") }.getOrDefault(emptyList())
}

private fun loadThumbnail(context: Context, item: RecentMedia): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        context.contentResolver.loadThumbnail(item.uri, Size(320, 320), null)
    } else {
        val id = ContentUris.parseId(item.uri)
        @Suppress("DEPRECATION")
        if (item.isVideo) {
            MediaStore.Video.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } else {
            MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        }
    }
}.getOrNull()
