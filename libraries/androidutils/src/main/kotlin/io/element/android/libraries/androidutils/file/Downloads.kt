/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.androidutils.file

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.annotation.WorkerThread
import java.io.File
import java.io.IOException
import java.io.OutputStream

/** Copies a file to the device's downloads, where every app finds it. */
@WorkerThread
fun Context.saveToDownloads(file: File, name: String, mimeType: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveWithMediaStore(file, name, mimeType)
    } else {
        val target = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)
        target.outputStream().use { file.copyTo(it) }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun Context.saveWithMediaStore(file: File, name: String, mimeType: String) {
    val uri = saveWithUniqueFileName(name) { displayName ->
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    } ?: throw IOException("Unable to create the file in the downloads")
    checkNotNull(contentResolver.openOutputStream(uri)).use { file.copyTo(it) }
}

private fun File.copyTo(output: OutputStream) {
    inputStream().use { it.copyTo(output) }
}
