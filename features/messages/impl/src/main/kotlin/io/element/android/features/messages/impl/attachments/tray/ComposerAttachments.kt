/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.tray

import android.content.Context
import android.net.Uri
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.UUID

/** The message box of a chat, or of one of its threads. */
data class ComposerPlace(val roomId: RoomId, val threadRoot: ThreadId?)

/**
 * @property items what's waiting to be sent.
 * @property preparing what's being made ready to be sent, which can still be stopped.
 * @property returnedTexts texts that couldn't be sent with their files, for the message box to take back.
 */
data class ComposerTray(
    val items: List<AttachedMedia> = emptyList(),
    val preparing: List<AttachedMedia> = emptyList(),
    val returnedTexts: List<ComposerDraft> = emptyList(),
)

/** What's attached in the message boxes. It stays there while the app is open, also when the chat is left. */
@SingleIn(SessionScope::class)
@Inject
class ComposerAttachments(
    @ApplicationContext private val context: Context,
    private val dispatchers: CoroutineDispatchers,
) {
    private val trays = MutableStateFlow<Map<ComposerPlace, ComposerTray>>(emptyMap())

    fun tray(place: ComposerPlace): Flow<ComposerTray> = trays.map { it[place] ?: EMPTY }.distinctUntilChanged()

    fun current(place: ComposerPlace): ComposerTray = trays.value[place] ?: EMPTY

    fun add(place: ComposerPlace, items: List<AttachedMedia>) = change(place) { it.copy(items = it.items + items) }

    fun remove(place: ComposerPlace, id: String) {
        change(place) { tray -> tray.copy(items = tray.items.filterNot { it.id == id }) }
            .items
            .filter { it.id == id }
            .forEach(::deleteFiles)
    }

    fun removeAll(place: ComposerPlace) {
        change(place) { it.copy(items = emptyList()) }.items.forEach(::deleteFiles)
    }

    /** Changes one of the items, and returns whether it was still there. */
    fun update(place: ComposerPlace, id: String, change: (AttachedMedia) -> AttachedMedia): Boolean {
        return change(place) { tray -> tray.copy(items = tray.items.map { if (it.id == id) change(it) else it }) }
            .items
            .any { it.id == id }
    }

    /** Takes everything out of the message box, to be sent. */
    fun take(place: ComposerPlace): List<AttachedMedia> {
        return change(place) { it.copy(items = emptyList(), preparing = it.preparing + it.items) }.items
    }

    /** They are being sent, or were given back: nothing to stop anymore. */
    fun onPrepared(place: ComposerPlace, items: List<AttachedMedia>) {
        val ids = items.map { it.id }.toSet()
        change(place) { tray -> tray.copy(preparing = tray.preparing.filterNot { it.id in ids }) }
    }

    /** Puts what wasn't sent back in the message box, before what was attached since. */
    fun giveBack(place: ComposerPlace, items: List<AttachedMedia>, text: ComposerDraft?) {
        val ids = items.map { it.id }.toSet()
        change(place) { tray ->
            tray.copy(
                items = items + tray.items,
                preparing = tray.preparing.filterNot { it.id in ids },
                returnedTexts = tray.returnedTexts + listOfNotNull(text),
            )
        }
    }

    fun takeReturnedTexts(place: ComposerPlace): List<ComposerDraft> = change(place) { it.copy(returnedTexts = emptyList()) }.returnedTexts

    /** Attaches a copy of [localMedia], whose own file is gone or replaced soon. */
    suspend fun copyOf(localMedia: LocalMedia): AttachedMedia = withContext(dispatchers.io) {
        runCatchingExceptions {
            val name = File(localMedia.info.filename).name.ifEmpty { "file" }
            val copy = File(newDirectory(), name)
            val input = context.contentResolver.openInputStream(localMedia.uri) ?: error("Nothing to read")
            input.use { from -> copy.outputStream().use { from.copyTo(it) } }
            AttachedMedia(Attachment.Media(localMedia.copy(uri = Uri.fromFile(copy))), ownFile = copy)
        }.getOrElse {
            Timber.w(it, "Failed to copy what was attached")
            AttachedMedia(Attachment.Media(localMedia))
        }
    }

    /** A directory for one file only, so that files of the same name don't replace each other. */
    fun newDirectory(): File {
        val root = File(context.cacheDir, "attached")
        // What was left when the app was last closed.
        root.listFiles()?.filter { it.name != THIS_RUN }?.forEach { it.deleteRecursively() }
        return File(root, "$THIS_RUN/${UUID.randomUUID()}").apply { mkdirs() }
    }

    fun deleteFiles(item: AttachedMedia) {
        item.editedFile?.safeDelete()
        item.ownFile?.parentFile?.deleteRecursively()
    }

    /** Returns what was there before. */
    private fun change(place: ComposerPlace, change: (ComposerTray) -> ComposerTray): ComposerTray {
        return trays.getAndUpdate { trays ->
            val changed = change(trays[place] ?: EMPTY)
            if (changed == EMPTY) trays - place else trays + (place to changed)
        }[place] ?: EMPTY
    }

    private companion object {
        val EMPTY = ComposerTray()
        val THIS_RUN = UUID.randomUUID().toString()
    }
}
