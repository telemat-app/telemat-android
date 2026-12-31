/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEdits
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import java.io.File
import java.util.UUID

/**
 * A photo, video or file waiting in the message box.
 *
 * @property media what's shown and sent: the edited image, once it's edited.
 * @property original what was attached, which editing starts from again.
 * @property ownFile the copy made of it, when what was attached doesn't stay: a photo of the camera, a sticker of the keyboard.
 * @property compressImages what the user chose for this one, or null for what the settings say.
 * @property videoPreset like [compressImages].
 */
data class AttachedMedia(
    val media: Attachment.Media,
    val id: String = UUID.randomUUID().toString(),
    val original: LocalMedia = media.localMedia,
    val edits: AttachmentImageEdits = AttachmentImageEdits(),
    val editedFile: File? = null,
    val ownFile: File? = null,
    val compressImages: Boolean? = null,
    val videoPreset: VideoCompressionPreset? = null,
)
