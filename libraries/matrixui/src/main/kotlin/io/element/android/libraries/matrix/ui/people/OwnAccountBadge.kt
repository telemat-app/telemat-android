/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.people

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.telemat.OwnAccount
import io.element.android.libraries.matrixmedia.api.MediaRequestData

/** Which of the user's accounts on a messenger: its photo, or its number. */
@Composable
fun OwnAccountBadge(account: OwnAccount, size: Dp, modifier: Modifier = Modifier) {
    val badge = modifier
        .size(size)
        .border(1.5.dp, ElementTheme.colors.bgCanvasDefault, CircleShape)
        .padding(1.5.dp)
        .clip(CircleShape)
        .background(ElementTheme.colors.bgActionPrimaryRest)
    val photo = account.photo
    if (photo == null) {
        Box(modifier = badge, contentAlignment = Alignment.Center) {
            Text(
                text = account.number.toString(),
                color = ElementTheme.colors.textOnSolidPrimary,
                style = TextStyle(fontSize = (size.value * 0.5f).sp, fontWeight = FontWeight.Bold),
            )
        }
    } else {
        AsyncImage(
            model = MediaRequestData(MediaSource(photo), MediaRequestData.Kind.Thumbnail(PHOTO_SIZE)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = badge,
        )
    }
}

private const val PHOTO_SIZE = 96L
