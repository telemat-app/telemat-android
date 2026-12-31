/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.transcription

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.preferences.impl.TelematSettings
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.matrix.api.telemat.TRANSCRIPTION_LANGUAGES

/** A summary of the transcription languages, e.g. "Ukrainian, English · never Russian", or "Any language". */
internal fun TelematSettings.Languages.summary(): String {
    fun names(codes: List<String>) = codes.joinToString { code -> TRANSCRIPTION_LANGUAGES.firstOrNull { it.first == code }?.second ?: code }
    val parts = listOfNotNull(
        spoken.takeIf { it.isNotEmpty() }?.let(::names),
        excluded.takeIf { it.isNotEmpty() }?.let { "never " + names(it) },
    )
    return parts.joinToString(" · ").ifEmpty { "Any language" }
}

/** Picks the languages voice messages are written in, and those they're never written as. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TranscriptionLanguagesDialog(
    languages: TelematSettings.Languages,
    onSave: (TelematSettings.Languages) -> Unit,
    onDismiss: () -> Unit,
) {
    var spoken by remember { mutableStateOf(languages.spoken) }
    var excluded by remember { mutableStateOf(languages.excluded) }
    @Composable
    fun Choice(title: String, description: String, picked: List<String>, onChange: (List<String>) -> Unit) {
        Text(text = title, style = ElementTheme.typography.fontBodyLgMedium)
        Text(text = description, style = ElementTheme.typography.fontBodySmRegular, color = ElementTheme.colors.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TRANSCRIPTION_LANGUAGES.forEach { (code, name) ->
                FilterChip(
                    selected = code in picked,
                    onClick = { onChange(if (code in picked) picked - code else picked + code) },
                    label = { Text(name) },
                )
            }
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp)) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = "Transcription languages", style = ElementTheme.typography.fontHeadingSmMedium)
                Choice(
                    title = "Languages you speak",
                    description = "Voice messages are written in the likeliest of these. None picked: any language.",
                    picked = spoken,
                    onChange = { spoken = it },
                )
                Choice(
                    title = "Never written as",
                    description = "E.g. Russian, so Ukrainian speech isn't written in Russian. Texts made before stay as they are.",
                    picked = excluded,
                    onChange = { excluded = it },
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(text = "Cancel", onClick = onDismiss)
                    TextButton(text = "Save", onClick = { onSave(TelematSettings.Languages(spoken, excluded)) })
                }
            }
        }
    }
}
