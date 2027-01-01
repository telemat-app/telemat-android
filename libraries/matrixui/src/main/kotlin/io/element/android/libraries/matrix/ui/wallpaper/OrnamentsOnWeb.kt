/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val ORNAMENTS_URL = "https://telemat.app/ornaments"
private const val CATALOGUE = "catalogue.json"
private const val MAX_BYTES = 2_000_000
private const val MAX_CACHED_TILES = 6
private val TIMEOUT = 15.seconds
private val ID = Regex("[a-z0-9_]+")
private val VERSION = Regex("[0-9a-f]+")

/**
 * The ornaments to choose from, as they are on telemat.app now: new ones are there without an update of the app. Without a
 * connection it's those of the last time, and before the first one those that came with the app.
 */
object Ornaments {
    private val _groups = MutableStateFlow(BUILT_IN_ORNAMENTS)
    val groups: StateFlow<List<OrnamentGroup>> = _groups.asStateFlow()

    private val refreshing = Mutex()
    private var isStoredRead = false
    private var refreshed: TimeSource.Monotonic.ValueTimeMark? = null

    /** Gets the list, unless it was got within [maxAge]. */
    suspend fun refresh(context: Context, maxAge: Duration) = withContext(Dispatchers.IO) {
        refreshing.withLock {
            val folder = folder(context)
            val stored = File(folder, CATALOGUE)
            if (!isStoredRead) {
                isStoredRead = true
                if (stored.exists()) runCatchingExceptions { _groups.value = parseOrnaments(stored.readText()) }
            }
            if (refreshed?.let { it.elapsedNow() < maxAge } == true) return@withLock
            runCatchingExceptions {
                val text = download(CATALOGUE).decodeToString()
                _groups.value = parseOrnaments(text)
                stored.writeText(text)
                refreshed = TimeSource.Monotonic.markNow()
                // Tiles of older drawings.
                val current = _groups.value.flatMap { group -> group.ornaments.flatMap { listOf(it.tileName(true), it.tileName(false)) } }.toSet()
                folder.listFiles()?.filter { it.name != CATALOGUE && it.name !in current }?.forEach { it.delete() }
            }.onFailure { Timber.w(it, "Failed to get the ornaments") }
        }
    }

    /** The tile of an ornament, which is kept once it's been downloaded; null when it can't be. */
    internal suspend fun tile(context: Context, ornament: Ornament, isLight: Boolean): ImageBitmap? = cachedTile(ornament, isLight)
        ?: readTile(context, ornament, isLight)?.asImageBitmap()?.also { tiles.put(ornament.tileName(isLight), it) }

    /** A tile seen lately, for it to be there at once when a chat is opened. */
    internal fun cachedTile(ornament: Ornament, isLight: Boolean): ImageBitmap? = tiles.get(ornament.tileName(isLight))

    private val tiles = LruCache<String, ImageBitmap>(MAX_CACHED_TILES)

    private suspend fun readTile(context: Context, ornament: Ornament, isLight: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        val builtIn = if (isLight) ornament.light else ornament.dark
        if (builtIn != null) return@withContext BitmapFactory.decodeResource(context.resources, builtIn)
        runCatchingExceptions {
            val name = ornament.tileName(isLight)
            val file = File(folder(context), name)
            val bytes = if (file.exists()) {
                file.readBytes()
            } else {
                download("${ornament.id}-${if (isLight) "light" else "dark"}.webp?${ornament.version}").also { file.writeBytes(it) }
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Not a picture").also { file.delete() }
        }
            .onFailure { Timber.w(it, "Failed to get the ornament ${ornament.id}") }
            .getOrNull()
    }

    private fun folder(context: Context) = File(context.filesDir, "ornaments").apply { mkdirs() }

    private fun Ornament.tileName(isLight: Boolean) = "$id-$version-${if (isLight) "light" else "dark"}.webp"

    private fun download(path: String): ByteArray {
        val connection = URL("$ORNAMENTS_URL/$path").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT.inWholeMilliseconds.toInt()
            connection.readTimeout = TIMEOUT.inWholeMilliseconds.toInt()
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode} for $path")
            val bytes = connection.inputStream.use { it.readNBytesUpTo(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) throw IOException("$path is too large")
            return bytes
        } finally {
            connection.disconnect()
        }
    }
}

private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val read = read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** Reads the list; the tiles of a drawing that came with the app aren't downloaded. */
internal fun parseOrnaments(json: String): List<OrnamentGroup> {
    val builtIn = BUILT_IN_ORNAMENTS.flatMap { it.ornaments }.associateBy { it.id to it.version }
    val groups = JSONArray(json)
    return (0 until groups.length()).map { groups.getJSONObject(it) }.map { group ->
        val ornaments = group.getJSONArray("ornaments")
        OrnamentGroup(
            title = group.getString("group"),
            ornaments = (0 until ornaments.length()).map { ornaments.getJSONObject(it) }.mapNotNull { item ->
                val id = item.getString("id")
                val version = item.getString("version")
                // They become names of files.
                if (!ID.matches(id) || !VERSION.matches(version)) return@mapNotNull null
                Ornament(
                    id = id,
                    title = item.getString("title"),
                    about = item.getString("about"),
                    light = builtIn[id to version]?.light,
                    dark = builtIn[id to version]?.dark,
                    version = version,
                )
            },
        )
    }.filter { it.ornaments.isNotEmpty() }.ifEmpty { error("No ornaments") }
}

/** The ornaments, looked up again when they were got longer than [maxAge] ago. */
@Composable
fun rememberOrnaments(maxAge: Duration = 6.hours): List<OrnamentGroup> {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(Unit) { Ornaments.refresh(context, maxAge) }
    val groups by Ornaments.groups.collectAsState()
    return groups
}

/** For where one is chosen: the newest ones are wanted there. */
internal val WHILE_CHOOSING = 1.minutes
