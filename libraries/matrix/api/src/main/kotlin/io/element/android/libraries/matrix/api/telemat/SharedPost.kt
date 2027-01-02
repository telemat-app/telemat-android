/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.telemat

import java.net.URI
import java.net.URISyntaxException

/**
 * A reel, post or story someone shared on Instagram or Messenger. The bridges send its picture with a caption of a link,
 * and sometimes a title and what it was a reply to. Telemat for the web has the same (sharedPost.ts).
 *
 * @property title what the post says, or whose it is.
 * @property context e.g. "Replied to @anna's story".
 */
data class SharedPost(
    val kind: Kind,
    val network: String,
    val url: String,
    val title: String? = null,
    val text: String? = null,
    val context: String? = null,
) {
    enum class Kind(val icon: String) { Reel("🎬"), Post("📷"), Story("📷"), Video("📹"), Event("📅"), Listing("🏷️") }

    /** For the chat list: "🎬 Reel · Title". */
    val preview: String
        get() = listOfNotNull("${kind.icon} ${context ?: kind.name}", title ?: text?.lineSequence()?.first()).joinToString(" · ")
}

private val HOSTS = listOf(
    Regex("(?:www\\.)?instagram\\.com") to "Instagram",
    Regex("(?:(?:www|m|web|l)\\.)?facebook\\.com|fb\\.(?:watch|me)") to "Facebook",
    Regex("(?:www\\.)?threads\\.(?:net|com)") to "Threads",
)

private val KINDS = listOf(
    Regex("^/(?:[\\w.]+/)?(?:reels?|share/r)/") to SharedPost.Kind.Reel,
    Regex("^/stories/|^/story\\.php") to SharedPost.Kind.Story,
    Regex("^/(?:tv|watch|share/v)\\b|/videos/") to SharedPost.Kind.Video,
    Regex("^/events/") to SharedPost.Kind.Event,
    Regex("^/marketplace/") to SharedPost.Kind.Listing,
)

// A link of a bridge's: with itself as its text, in angle brackets, or on a line of its own.
private val LINK = Regex("""\[(https?://[^\]\s]+)]\(https?://[^)\s]+\)|<(https?://[^>\s]+)>|^(https?://\S+)$""", RegexOption.MULTILINE)
private val BOLD = Regex("""\*\*(.+)\*\*""")

/** The shared post a caption of a picture or a video tells of, or null for any other caption. */
fun parseSharedPost(caption: String): SharedPost? = LINK.findAll(caption).firstNotNullOfOrNull { match ->
    val url = match.groupValues.drop(1).first { it.isNotEmpty() }
    val uri = try {
        URI(url)
    } catch (_: URISyntaxException) {
        null
    }
    val network = uri?.host?.let { host -> HOSTS.find { it.first.matches(host) } }?.second ?: return@firstNotNullOfOrNull null
    val lines = caption.replace(LINK, "").lines().map { it.trim() }.filter { it.isNotEmpty() }
    val (context, rest) = lines.partition { it.startsWith(">") }
    val title = rest.firstOrNull()?.let { BOLD.matchEntire(it) }?.groupValues?.get(1)
    SharedPost(
        kind = KINDS.find { it.first.containsMatchIn(uri.path.orEmpty()) }?.second ?: SharedPost.Kind.Post,
        network = network,
        url = url,
        title = title,
        text = (if (title == null) rest else rest.drop(1)).joinToString("\n").ifEmpty { null },
        context = context.joinToString(" ") { it.removePrefix(">").trim() }.ifEmpty { null },
    )
}
