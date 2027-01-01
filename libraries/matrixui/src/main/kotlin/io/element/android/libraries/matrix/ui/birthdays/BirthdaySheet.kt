/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.birthdays

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.matrix.api.telemat.Birthday
import java.time.LocalDate
import java.time.Month
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Someone else's birthday, for the list of the next ones. */
data class ComingBirthday(val name: String, val birthday: Birthday)

private const val SHOWN = 5

/** Filling in the birthdays people show on Telegram: how far it is, and whether it goes on. */
data class TelegramBirthdays(val text: String?, val isBusy: Boolean, val onFill: () -> Unit)

/** Writes down when the person of a chat was born, to be reminded of the day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BirthdaySheet(
    name: String,
    current: Birthday?,
    coming: List<ComingBirthday>,
    isDayBefore: Boolean,
    onDayBeforeChange: (Boolean) -> Unit,
    onSave: (Birthday?) -> Unit,
    onDismiss: () -> Unit,
    telegram: TelegramBirthdays? = null,
) {
    val today = remember { LocalDate.now() }
    var month by rememberSaveable { mutableIntStateOf(current?.monthDay?.monthValue ?: today.monthValue) }
    var day by rememberSaveable { mutableIntStateOf(current?.monthDay?.dayOfMonth ?: 1) }
    val yearField = rememberTextFieldState(current?.year?.toString().orEmpty())
    val year = yearField.text.toString()
    val shownDay = day.coerceAtMost(Month.of(month).maxLength())
    val isYearValid = year.isEmpty() || year.length == 4 && year.toIntOrNull() in 1900..today.year

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "Birthday of $name", style = ElementTheme.typography.fontHeadingSmMedium)
            Text(
                text = "You're reminded in the morning of the day. Only you see it, on all your devices.",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Picker(shownDay.toString(), (1..Month.of(month).maxLength()).map { it.toString() }) { day = it + 1 }
                Picker(monthName(month), (1..12).map(::monthName), Modifier.weight(1f)) { month = it + 1 }
            }
            TextField(
                state = yearField,
                label = "Year, if you know it",
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = InputTransformation.maxLength(4),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ListItem(
            content = { Text("The day before too") },
            supportingContent = { Text("For all birthdays") },
            trailingContent = ListItemContent.Switch(checked = isDayBefore),
            onClick = { onDayBeforeChange(!isDayBefore) },
        )
        Button(
            text = "Save",
            enabled = isYearValid,
            onClick = { onSave(Birthday(MonthDay.of(month, shownDay), year.toIntOrNull())) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (current != null) {
            ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Delete())),
                style = ListItemStyle.Destructive,
                onClick = { onSave(null) },
            ) { Text("Remove the birthday") }
        }
        if (telegram != null) {
            ListItem(
                content = { Text("Fill in from Telegram") },
                supportingContent = { Text(telegram.text ?: "The birthdays people show there") },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Download())),
                enabled = !telegram.isBusy,
                onClick = telegram.onFill,
            )
        }
        if (coming.isNotEmpty()) {
            Text(
                text = "Coming up",
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp),
            )
            coming.sortedBy { it.birthday.daysLeft(today) }.take(SHOWN).forEach { (who, birthday) ->
                ListItem(
                    content = { Text(who) },
                    supportingContent = { Text(birthday.describe(today)) },
                )
            }
        }
    }
}

@Composable
private fun Picker(text: String, options: List<String>, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Column(modifier = modifier) {
        OutlinedButton(text = text, onClick = { isOpen = true }, modifier = if (modifier == Modifier) Modifier else Modifier.fillMaxWidth())
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        isOpen = false
                        onPick(index)
                    },
                )
            }
        }
    }
}

private fun monthName(month: Int): String =
    Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()).replaceFirstChar { it.titlecase() }

/** "Today", "Tomorrow" or "17 May, in 12 days", with the age if the year is known. */
private fun Birthday.describe(today: LocalDate): String {
    val date = next(today).format(DateTimeFormatter.ofPattern("d MMMM"))
    val left = when (val days = daysLeft(today)) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> "$date, in $days days"
    }
    return left + age(today)?.let { " · turns $it" }.orEmpty()
}
