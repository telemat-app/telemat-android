/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.telemat.CallSummary
import io.element.android.features.messages.impl.telemat.LocalTelematChat
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.EventId

private const val PREFIX = "📝 Call transcript, "
private const val COLLAPSED_LINES = 3

// Shorter ones are read as fast as a summary.
private const val MIN_LINES_TO_SUM_UP = 4
private val LINE = Regex("^\\[[^]]*] (.+?): (.*)$")
private val FIRST_LINE = Regex("^\\[", RegexOption.MULTILINE)

/** What a call's transcript has, taken apart: its title, the summary it came with, and who said what. */
internal data class CallTranscript(val title: String, val summary: String?, val text: String) {
    val lines: List<Pair<String, String>>
        get() = text.lines().mapNotNull { line -> LINE.find(line)?.destructured?.let { (name, said) -> name to said } }
}

/** The transcript in a message the last one to leave a call posted, or null for any other message. */
internal fun callTranscript(body: String): CallTranscript? {
    if (!body.startsWith(PREFIX)) return null
    // Each thing said starts with its time: "[21:00] Seva: shall we start?".
    val start = FIRST_LINE.find(body)?.range?.first ?: return null
    val title = body.lineSequence().first()
    if (title.length > start) return null
    return CallTranscript(
        title = title.removePrefix("📝 "),
        summary = body.substring(title.length, start).trim().ifEmpty { null },
        text = body.substring(start).trim(),
    )
}

/** A call's transcript: its summary, if there's one, and the whole text folded under it. */
@Composable
internal fun TimelineItemCallTranscriptView(
    transcript: CallTranscript,
    eventId: EventId?,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflows by rememberSaveable { mutableStateOf(false) }
    val assistant = LocalTelematChat.current?.assistant
    val asked = assistant?.callSummaries?.collectAsState()?.value?.get(eventId)
    val isOffered = assistant?.isOffered?.collectAsState(false)?.value == true
    val summary = transcript.summary ?: (asked as? CallSummary.Done)?.text
    val lines = remember(transcript) { transcript.lines }
    Column(modifier = modifier.widthIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(
                imageVector = CompoundIcons.VideoCall(),
                contentDescription = null,
                tint = ElementTheme.colors.iconSecondary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = transcript.title,
                style = ElementTheme.typography.fontBodyXsMedium,
                color = ElementTheme.colors.textSecondary,
            )
        }
        if (summary != null) {
            Text(
                text = summary,
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textPrimary,
            )
        }
        Text(
            text = transcript.text,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = if (summary == null) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (overflows || expanded) {
                CardLink(if (expanded) "Show less" else "Show more") { expanded = !expanded }
            }
            if (summary == null && isOffered && eventId != null && lines.size >= MIN_LINES_TO_SUM_UP) {
                when (asked) {
                    CallSummary.Loading -> Text(
                        text = "Summing up…",
                        style = ElementTheme.typography.fontBodySmMedium,
                        color = ElementTheme.colors.textSecondary,
                    )
                    else -> CardLink(if (asked == CallSummary.Failed) "Couldn't sum it up. Try again" else "Sum up") {
                        assistant.sumUpCall(eventId, lines)
                    }
                }
            }
        }
    }
}

/** A link, so the message keeps its long press for the actions menu. */
@Composable
private fun CardLink(text: String, onClick: () -> Unit) {
    val linkStyles = TextLinkStyles(style = SpanStyle(color = ElementTheme.colors.textActionAccent))
    Text(
        text = buildAnnotatedString {
            withLink(LinkAnnotation.Clickable(tag = text, styles = linkStyles) { onClick() }) { append(text) }
        },
        style = ElementTheme.typography.fontBodySmMedium,
    )
}
