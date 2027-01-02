/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContentPreviewParam
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationValue
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import io.element.android.libraries.model3d.Model3dParser
import io.element.android.libraries.model3d.Model3dScene
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayoutData
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * https://www.figma.com/design/G1xy0HDZKJf5TCRFmKb5d5/Compound-Android-Components?node-id=2019-6477&t=2yr7kvVEdtsP4p26-4
 */
@Composable
fun TimelineItemFileView(
    content: TimelineItemFileContent,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit,
    contentValidationValue: ContentValidationValue,
    modifier: Modifier = Modifier,
) {
    val picture = content.model3dPicture()
    if (picture != null && contentValidationValue == ContentValidationValue.Valid) {
        Column(modifier = modifier.width(280.dp)) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(8 / 5f).clip(RoundedCornerShape(10.dp)).background(Color(Model3dScene.BACKGROUND))) {
                AsyncImage(
                    model = picture,
                    contentScale = ContentScale.Crop,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    "3D",
                    color = Color.White,
                    style = ElementTheme.typography.fontBodyXsMedium,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            FileDescription(content, contentValidationValue, onContentLayoutChange, Modifier.padding(top = 6.dp))
        }
    } else {
        FileDescription(content, contentValidationValue, onContentLayoutChange, modifier)
    }
}

// Larger ones are only read when they're opened, if they came without a picture.
private const val MODEL_PICTURE_MAX_BYTES = 8 * 1024 * 1024

/** The picture of a point cloud or 3D model: what came with it, else made from the file by the app's image loader. */
private fun TimelineItemFileContent.model3dPicture(): MediaRequestData? = when {
    Model3dParser.kindOf(filename) == null -> null
    thumbnailSource != null -> MediaRequestData(thumbnailSource, MediaRequestData.Kind.Content)
    (fileSize ?: Long.MAX_VALUE) <= MODEL_PICTURE_MAX_BYTES -> MediaRequestData(mediaSource, MediaRequestData.Kind.File(filename, mimeType))
    else -> null
}

@Composable
private fun FileDescription(
    content: TimelineItemFileContent,
    contentValidationValue: ContentValidationValue,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit,
    modifier: Modifier,
) {
    TimelineItemAttachmentView(
        icon = CompoundIcons.Attachment(),
        iconContentDescription = stringResource(CommonStrings.common_file),
        filename = content.filename,
        fileExtensionAndSize = content.fileExtensionAndSize,
        onContentLayoutChange = onContentLayoutChange,
        modifier = modifier,
        contentValidationValue = contentValidationValue,
    )
}

@PreviewsDayNight
@Composable
internal fun TimelineItemFileViewPreview(@PreviewParameter(TimelineItemFileContentPreviewParam::class) content: TimelineItemFileContent) {
    ElementTimelineItemPreview {
        TimelineItemFileView(
            content,
            onContentLayoutChange = {},
            contentValidationValue = ContentValidationValue.Valid,
        )
    }
}
