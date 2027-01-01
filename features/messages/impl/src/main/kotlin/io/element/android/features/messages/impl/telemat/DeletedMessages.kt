/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.telemat

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeImage
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.deleted.DeletedFile
import io.element.android.libraries.matrix.api.deleted.DeletedMessage
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.ui.scheduled.formatSendAt
import io.element.android.libraries.matrixmedia.api.MediaRequestData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/** What the chat's deleted messages said, where the homeserver kept a copy for the user. */
@SingleIn(RoomScope::class)
@Inject
class DeletedMessages(
    private val client: MatrixClient,
    private val room: JoinedRoom,
    private val snackbarDispatcher: SnackbarDispatcher,
) {
    private val service = client.deletedMessagesService

    /** Whether a deleted message may have a copy, so that seeing it is offered. */
    val mayHaveCopies get() = isKeeping || (service.isOnByDefault.value != null && service.hasCopies)

    private val _shown = MutableStateFlow<EventId?>(null)

    /** The one being looked at. */
    val shown: StateFlow<EventId?> = _shown.asStateFlow()

    /** Whether a copy of what's deleted now is kept. */
    val isKeeping: Boolean
        get() {
            val isOnByDefault = service.isOnByDefault.value ?: return false
            return client.telemat.settings.flow.value.keepDeleted ?: isOnByDefault
        }

    suspend fun load() = service.refresh()

    fun show(eventId: EventId) {
        _shown.value = eventId
    }

    fun hide() {
        _shown.value = null
    }

    suspend fun get(eventId: EventId): Result<DeletedMessage?> = service.get(room.roomId, eventId)
        .onFailure { Timber.e(it, "Failed to load a deleted message") }

    suspend fun nameOf(userId: UserId): String {
        return if (userId == client.sessionId) "you" else room.userDisplayName(userId).getOrNull() ?: userId.value
    }

    fun erase(eventId: EventId) {
        hide()
        client.sessionCoroutineScope.launch {
            val text = service.erase(eventId).fold(
                onSuccess = { "Deleted for good" },
                onFailure = { "Couldn't delete it. Check your connection and try again." },
            )
            snackbarDispatcher.post(SnackbarMessage(messageResId = 0, text = text))
        }
    }
}

/** What deleting a message does, to ask before it. */
internal fun TelematChat.deletionExplained(): String {
    val where = person.network?.let { ", and on $it too, if it still allows that" }.orEmpty()
    val kept = if (deletedMessages.isKeeping) " You can still see what it said, from its menu." else ""
    return "It's deleted for everyone in the chat$where.$kept"
}

/** A deleted message as it was, which only the user sees, and can delete for good. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeletedMessageSheet(messages: DeletedMessages, eventId: EventId, onOpenFile: (DeletedMessage, DeletedFile) -> Unit) {
    val loaded by produceState<AsyncData<DeletedMessage?>>(AsyncData.Loading(), eventId) {
        value = messages.get(eventId).fold(onSuccess = { AsyncData.Success(it) }, onFailure = { AsyncData.Failure(it) })
    }
    ModalBottomSheet(onDismissRequest = messages::hide, scrollable = true) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "Deleted message", style = ElementTheme.typography.fontHeadingSmMedium)
            when (val state = loaded) {
                is AsyncData.Success -> {
                    val message = state.data
                    if (message == null) {
                        Explanation(
                            "There's no copy of this message. Copies are kept of messages deleted while “Keep deleted messages” is on in " +
                                "Settings, but not of those that disappear by a chat's timer."
                        )
                    } else {
                        ShownMessage(messages, message, onOpenFile)
                    }
                }
                is AsyncData.Failure -> Explanation("Couldn't load it. Check your connection and try again.")
                else -> CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun Explanation(text: String) {
    Text(text = text, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary)
}

@Composable
private fun ShownMessage(messages: DeletedMessages, message: DeletedMessage, onOpenFile: (DeletedMessage, DeletedFile) -> Unit) {
    val sender by produceState("", message) { value = messages.nameOf(message.sender).replaceFirstChar(Char::uppercase) }
    val deletedBy by produceState("", message) { if (message.deletedBy != message.sender) value = " by ${messages.nameOf(message.deletedBy)}" }
    var isConfirming by remember { mutableStateOf(false) }
    if (isConfirming) {
        ConfirmationDialog(
            title = "Delete your copy?",
            content = "This can't be undone.",
            submitText = "Delete",
            destructiveSubmit = true,
            onSubmitClick = {
                isConfirming = false
                messages.erase(message.eventId)
            },
            onDismiss = { isConfirming = false },
        )
    }
    Column {
        Text(text = sender, style = ElementTheme.typography.fontBodyLgMedium)
        Explanation("Sent ${formatSendAt(message.sentAtMillis)}${if (message.wasEdited) ", edited later" else ""}")
        Explanation("Deleted ${formatSendAt(message.deletedAtMillis)}$deletedBy")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ElementTheme.colors.bgSubtleSecondary)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (message.isUnreadable) Explanation("It's encrypted, and this device doesn't have its key.")
        message.file?.let { file -> ShownFile(file, onClick = { onOpenFile(message, file) }) }
        message.text?.let { SelectionContainer { Text(text = it, style = ElementTheme.typography.fontBodyLgRegular) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "Only you can see this copy.",
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.weight(1f),
        )
        TextButton(text = "Delete for good", destructive = true, onClick = { isConfirming = true })
    }
}

@Composable
private fun ShownFile(file: DeletedFile, onClick: () -> Unit) {
    val picture = file.thumbnail ?: file.source.takeIf { file.mimeType.isMimeTypeImage() }
    if (picture != null) {
        AsyncImage(
            model = MediaRequestData(picture, MediaRequestData.Kind.Content),
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .heightIn(min = 48.dp, max = 320.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Open", onClick = onClick),
        )
    }
    if (picture == null || file.mimeType.isMimeTypeVideo()) {
        val size = file.size?.let { " · ${Formatter.formatShortFileSize(LocalContext.current, it)}" }.orEmpty()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "Open", onClick = onClick)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (file.mimeType.isMimeTypeVideo()) CompoundIcons.PlaySolid() else CompoundIcons.Attachment(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.size(20.dp),
            )
            Text(text = file.name + size, maxLines = 2, overflow = TextOverflow.Ellipsis, style = ElementTheme.typography.fontBodyMdMedium)
        }
    }
}
