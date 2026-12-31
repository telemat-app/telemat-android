/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.assistant

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.accounts.BridgeAccess
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.DropdownOption
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.components.preferences.PreferenceDropdown
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.withAccessToken
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale

/**
 * @param isAllowed null until the user was asked.
 * @param languages the codes of those the server translates to; none when it has no language model.
 */
data class AssistantSettings(
    val isAllowed: Boolean? = null,
    val language: String? = null,
    val languages: List<String> = emptyList(),
    val isSummingUpCalls: Boolean = false,
)

private data class Language(val code: String) : DropdownOption {
    @Composable
    override fun getText(): String = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
}

/** The languages the server's language model writes in, none when it has no model or can't be asked. */
internal suspend fun assistantLanguages(access: BridgeAccess): List<String> = runCatchingExceptions {
    access.tokens.withAccessToken(access.sessionId) { token ->
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(access.homeserverUrl.trimEnd('/') + "/_synapse/client/telemat/assistant")
                .header("Authorization", "Bearer $token")
                .build()
            OkHttpClient().newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use response.code to emptyList()
                val languages = JSONObject(response.body.string()).optJSONArray("languages")
                response.code to languages?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
            }
        }
    }.second
}.getOrDefault(emptyList())

/** Settings: the translations and summaries of the server's language model. Nothing without one. */
@Composable
internal fun AssistantSection(
    settings: AssistantSettings,
    onAllowedChange: (Boolean) -> Unit,
    onLanguageChange: (String) -> Unit,
    onCallSummaryChange: (Boolean) -> Unit,
) {
    if (settings.languages.isEmpty()) return
    var isAsking by remember { mutableStateOf(false) }
    PreferenceCategory(title = "Translate and catch me up") {
        ListItem(
            content = { Text("Translate and sum up on Telemat's server") },
            supportingContent = {
                Text(
                    when (settings.isAllowed) {
                        true -> "On: messages you translate or want to catch up on go to the server's language model, unencrypted. " +
                            "They aren't kept there."
                        false -> "Off: “Translate” in a message's menu and “Catch me up” in a chat with many unread messages are hidden."
                        null -> "“Translate” is in a message's menu, “Catch me up” in a chat with many unread messages. " +
                            "The first time in an encrypted chat, you're asked before anything is sent."
                    }
                )
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Cloud())),
            trailingContent = ListItemContent.Switch(checked = settings.isAllowed == true),
            onClick = { if (settings.isAllowed == true) onAllowedChange(false) else isAsking = true },
        )
        if (settings.isAllowed == true) {
            ListItem(
                content = { Text("Sum up my calls") },
                supportingContent = {
                    Text(
                        "After a call with transcription, its summary is put on top of the transcript in the chat. " +
                            "The last one to leave the call posts them."
                    )
                },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.VideoCall())),
                trailingContent = ListItemContent.Switch(checked = settings.isSummingUpCalls),
                onClick = { onCallSummaryChange(!settings.isSummingUpCalls) },
            )
        }
        if (settings.isAllowed != false) {
            val code = listOf(settings.language, Locale.getDefault().language).firstOrNull { it in settings.languages } ?: "en"
            PreferenceDropdown(
                icon = CompoundIcons.Translate(),
                dropDownIcon = CompoundIcons.ChevronUpDown(),
                title = "Translate into",
                selectedOption = Language(code),
                options = settings.languages.map(::Language).toImmutableList(),
                onSelectOption = { onLanguageChange(it.code) },
            )
        }
    }
    if (isAsking) {
        ServerAssistantDialog(
            onConfirm = {
                isAsking = false
                onAllowedChange(true)
            },
            onDismiss = { isAsking = false },
        )
    }
}
