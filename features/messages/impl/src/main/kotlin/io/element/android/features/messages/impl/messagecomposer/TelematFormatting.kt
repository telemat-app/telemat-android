/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.messagecomposer

import io.element.android.libraries.textcomposer.model.Message

private val CODE_SPAN = Regex("`([^`\n]+)`")
private val INLINE = listOf(
    Regex("""\[([^\]\n]+)]\(([^)\s]+)\)""") to """<a href="$2">$1</a>""",
    Regex("""\|\|(.+?)\|\|""") to """<span data-mx-spoiler>$1</span>""",
    Regex("""\*\*(.+?)\*\*""") to "<strong>$1</strong>",
    Regex("""~~(.+?)~~""") to "<del>$1</del>",
    Regex("""(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])""") to "<em>$1</em>",
    Regex("""(?<![\w_])_(?!\s)(.+?)(?<!\s)_(?![\w_])""") to "<em>$1</em>",
    Regex("""&lt;u&gt;(.+?)&lt;/u&gt;""") to "<u>$1</u>",
)

private fun escape(text: String) = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun inline(text: String): String = INLINE.fold(escape(text)) { html, (regex, replacement) -> regex.replace(html, replacement) }

/**
 * Telegram's spoilers (`||text||`) and underline (`<u>text</u>`), which the SDK's markdown doesn't have, sent as
 * HTML with the rest of the inline markdown, like Telemat for the web: bold, italic, strikethrough, code, links and
 * quotes. The plain body keeps the spoiler marks, and loses the underline's tags.
 */
internal fun Message.telematFormatted(): Message {
    if (html != null || (!markdown.contains("||") && !markdown.contains("<u>"))) return this
    val lines = markdown.lines()
    val html = buildString {
        var inQuote = false
        lines.forEachIndexed { index, line ->
            val quoted = line.startsWith("> ")
            if (quoted && !inQuote) append("<blockquote>")
            if (!quoted && inQuote) append("</blockquote>")
            inQuote = quoted
            val content = if (quoted) line.removePrefix("> ") else line
            var last = 0
            CODE_SPAN.findAll(content).forEach { match ->
                append(inline(content.substring(last, match.range.first)))
                append("<code>").append(escape(match.groupValues[1])).append("</code>")
                last = match.range.last + 1
            }
            append(inline(content.substring(last)))
            if (index < lines.lastIndex && !(quoted && !lines[index + 1].startsWith("> "))) append("<br>")
        }
        if (inQuote) append("</blockquote>")
    }
    return copy(markdown = markdown.replace("<u>", "").replace("</u>", ""), html = html)
}
