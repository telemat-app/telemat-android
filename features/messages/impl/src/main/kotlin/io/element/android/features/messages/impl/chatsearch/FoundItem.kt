/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.chatsearch

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import org.json.JSONArray
import org.json.JSONObject

/** The categories of the search in a chat, by the name the homeserver's search knows them by. */
enum class SearchKind(val apiName: String) {
    Text("text"),
    Media("media"),
    Video("video"),
    File("file"),
    Link("link"),
    Music("music"),
    Voice("voice"),
}

data class SearchParams(
    val kind: SearchKind,
    /** Words a message has to have, all of them, in any order and as any part of a word. */
    val query: String,
    /** Only messages sent before this time, in ms. */
    val before: Long?,
)

data class FoundSender(
    val id: UserId,
    val name: String?,
    val avatarUrl: String?,
)

/** Something found in a chat: a message, or one of its links or attachments. */
data class FoundItem(
    val eventId: EventId,
    val sender: FoundSender,
    val timestamp: Long,
    val content: FoundContent,
)

sealed interface FoundContent {
    data class Text(val text: String) : FoundContent

    data class Link(
        val url: String,
        val title: String?,
        val description: String?,
        val image: MediaSource?,
        /** The message it's in. */
        val text: String,
    ) : FoundContent

    data class Attachment(
        val type: Type,
        val source: MediaSource,
        val thumbnail: MediaSource?,
        val filename: String,
        val caption: String?,
        val mimeType: String,
        val size: Long?,
        val durationMs: Long?,
        val waveform: List<Float>?,
    ) : FoundContent {
        enum class Type { Image, Gif, Video, VideoMessage, VoiceMessage, Audio, File }
    }
}

private val GALLERY_TYPES = setOf("dm.filament.gallery", "m.gallery")
private val LINK = Regex("""(?:https?://|\bwww\.)[^\s<>"']+""", RegexOption.IGNORE_CASE)

// A sentence's or bracket's end isn't part of the link before it.
private val AFTER_LINK = Regex("""[.,;:!?)\]}*_]+$""")
private val HREF = Regex("""<a\s[^>]*href=["'](https?://[^"']+)""", RegexOption.IGNORE_CASE)
private val REPLY_QUOTE = Regex("""<mx-reply>.*?</mx-reply>""", RegexOption.DOT_MATCHES_ALL)

// Mentions of people and chats, not links someone sent.
private val MENTION = Regex("""^https?://matrix\.to/#/""", RegexOption.IGNORE_CASE)
private val WHITESPACE = Regex("""\s+""")

internal fun searchWords(query: String): List<String> = query.lowercase().split(WHITESPACE).filter { it.isNotEmpty() }

/**
 * What a message has of a category: nothing, when it isn't in it or doesn't have all the words. The homeserver's search
 * (chat_search.py in telemat-server) goes by the same rules.
 *
 * @param content the message's content, the edited one if it was edited.
 */
internal fun findIn(content: JSONObject, eventId: EventId, sender: FoundSender, timestamp: Long, params: SearchParams): List<FoundItem> {
    content.string("msgtype") ?: return emptyList()
    val gallery = if (content.string("msgtype") in GALLERY_TYPES) content.optJSONArray("itemtypes").objects() else null
    val links = linksOf(content)
    val text = messageText(content)
    val searched = buildList {
        add(text)
        add(content.string("filename"))
        gallery?.forEach { item ->
            add(item.string("body"))
            add(item.string("filename"))
        }
        links.forEach { add(it.url) }
    }.filterNotNull().joinToString("\n").lowercase()
    if (!searchWords(params.query).all { it in searched }) return emptyList()
    val found = when (params.kind) {
        SearchKind.Text -> {
            val shown = text.ifBlank { content.string("filename").orEmpty() }
            listOf(FoundContent.Text(shown)).filter { shown.isNotBlank() }
        }
        SearchKind.Link -> links
        // A gallery's newest item, its last, comes first like the messages do.
        else -> (gallery?.asReversed() ?: listOf(content)).mapNotNull { it.toAttachment() }.filter { params.kind in it.kinds() }
    }
    return found.map { FoundItem(eventId, sender, timestamp, it) }
}

private fun FoundContent.Attachment.kinds(): Set<SearchKind> = when (type) {
    FoundContent.Attachment.Type.Image,
    FoundContent.Attachment.Type.Gif -> setOf(SearchKind.Media)
    FoundContent.Attachment.Type.Video -> setOf(SearchKind.Media, SearchKind.Video)
    FoundContent.Attachment.Type.VideoMessage,
    FoundContent.Attachment.Type.VoiceMessage -> setOf(SearchKind.Voice)
    FoundContent.Attachment.Type.Audio -> setOf(SearchKind.Music)
    FoundContent.Attachment.Type.File -> setOf(SearchKind.File)
}

/** The attachment of a message, or of one item of a gallery. */
private fun JSONObject.toAttachment(): FoundContent.Attachment? {
    val info = optJSONObject("info") ?: JSONObject()
    val type = when (string("msgtype") ?: string("itemtype")) {
        "m.image" -> FoundContent.Attachment.Type.Image
        "m.video" -> when {
            opt("org.interferolog.circle") == true || info.opt("fi.mau.telegram.round_message") == true -> FoundContent.Attachment.Type.VideoMessage
            info.isSet("fi.mau.gif") || info.isSet("fi.mau.loop") || isSet("fi.mau.gif") -> FoundContent.Attachment.Type.Gif
            else -> FoundContent.Attachment.Type.Video
        }
        "m.audio" -> when {
            isSet("org.matrix.msc3245.voice") || isSet("org.matrix.msc3245.voice.v2") || isSet("m.voice") -> FoundContent.Attachment.Type.VoiceMessage
            else -> FoundContent.Attachment.Type.Audio
        }
        "m.file" -> FoundContent.Attachment.Type.File
        else -> return null
    }
    val source = mediaSource("url", "file") ?: return null
    val body = messageText(this)
    val filename = string("filename")
    val audio = optJSONObject("org.matrix.msc1767.audio")
    return FoundContent.Attachment(
        type = type,
        source = source,
        thumbnail = info.mediaSource("thumbnail_url", "thumbnail_file"),
        filename = filename ?: body,
        caption = body.takeIf { filename != null && it.isNotBlank() && it != filename },
        mimeType = info.string("mimetype") ?: when (type) {
            FoundContent.Attachment.Type.Image -> "image/*"
            FoundContent.Attachment.Type.Gif,
            FoundContent.Attachment.Type.Video,
            FoundContent.Attachment.Type.VideoMessage -> "video/*"
            FoundContent.Attachment.Type.VoiceMessage,
            FoundContent.Attachment.Type.Audio -> "audio/*"
            FoundContent.Attachment.Type.File -> "application/octet-stream"
        },
        size = info.optLong("size").takeIf { it > 0 },
        durationMs = (info.optLong("duration").takeIf { it > 0 } ?: audio?.optLong("duration"))?.takeIf { it > 0 },
        waveform = audio?.optJSONArray("waveform")
            ?.let { waveform -> List(waveform.length()) { (waveform.optDouble(it, 0.0) / WAVEFORM_MAX).toFloat().coerceIn(0f, 1f) } }
            ?: emptyList<Float>().takeIf { type == FoundContent.Attachment.Type.VoiceMessage },
    )
}

/** The message's text, without the quote older clients put before a reply. */
private fun messageText(content: JSONObject): String {
    val body = content.string("body").orEmpty()
    val isReply = content.optJSONObject("m.relates_to")?.has("m.in_reply_to") == true
    if (!isReply || !body.startsWith("> ")) return body
    return body.lines().dropWhile { it.startsWith("> ") }.joinToString("\n").trimStart('\n')
}

/** The links of a message, with the page's title and picture where its sender attached a preview. */
private fun linksOf(content: JSONObject): List<FoundContent.Link> {
    val text = messageText(content)
    val html = content.string("formatted_body").orEmpty().replace(REPLY_QUOTE, "")
    val urls = LINK.findAll(text).map { it.value.replace(AFTER_LINK, "") } +
        HREF.findAll(html).map { it.groupValues[1].replace("&amp;", "&") }
    val previews = content.optJSONArray("com.beeper.linkpreviews").objects()
    return urls
        .filterNot { MENTION.containsMatchIn(it) }
        .map { found -> found to if (found.startsWith("www.", ignoreCase = true)) "https://$found" else found }
        // The same address in the text and as its link, which may end with a slash more.
        .distinctBy { (_, url) -> url.removeSuffix("/") }
        .map { (found, url) ->
            val preview = previews.firstOrNull { it.string("matched_url") == found || it.string("og:url") == url }
            FoundContent.Link(
                url = url,
                title = preview?.string("og:title"),
                description = preview?.string("og:description"),
                image = preview?.mediaSource("og:image", "beeper:image:encryption"),
                text = text,
            )
        }
        .toList()
}

/** The media at a key, or the encrypted one at another. */
private fun JSONObject.mediaSource(urlKey: String, fileKey: String): MediaSource? {
    val file = optJSONObject(fileKey)
    val url = file?.string("url") ?: string(urlKey)
    if (url?.startsWith("mxc://") != true) return null
    // As the SDK writes its sources, which is what it reads the key of an encrypted one from.
    return MediaSource(url, file?.let { JSONObject().put("file", it).toString() })
}

internal fun JSONObject.string(key: String): String? = opt(key) as? String

private fun JSONObject.isSet(key: String): Boolean = when (val value = opt(key)) {
    null, JSONObject.NULL, false -> false
    else -> value != ""
}

internal fun JSONArray?.objects(): List<JSONObject> = this?.let { array -> List(array.length()) { array.optJSONObject(it) }.filterNotNull() }.orEmpty()

private const val WAVEFORM_MAX = 1024
