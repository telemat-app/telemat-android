/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.names

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField

private const val MAX_LENGTH = 100

/**
 * Asks for the user's own name for a chat.
 *
 * @param name what it's called now.
 * @param isOwn whether that's the user's own name already.
 * @param isPerson whether it's for all the chats with a person.
 * @param onSave gets null to have the chat's name again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatNameSheet(
    name: String,
    isOwn: Boolean,
    isPerson: Boolean,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val field = rememberTextFieldState(name, initialSelection = TextRange(0, name.length))
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Your own name", style = ElementTheme.typography.fontHeadingSmMedium)
            Text(
                text = (if (isPerson) "For this person, in all your chats with them." else "For this chat.") + " On all your devices; nobody else sees it.",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
            TextField(
                state = field,
                label = "Name",
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = InputTransformation.maxLength(MAX_LENGTH),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                text = "Save",
                enabled = field.text.isNotBlank(),
                onClick = { if (field.text.toString().trim() == name) onDismiss() else onSave(field.text.toString().trim()) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (isOwn) {
                TextButton(text = "Use the name it had", onClick = { onSave(null) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
