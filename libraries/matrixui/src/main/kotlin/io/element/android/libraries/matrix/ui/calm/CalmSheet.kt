/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.calm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.telemat.AccountSettings
import io.element.android.libraries.matrix.api.telemat.CalmSetting
import io.element.android.libraries.matrix.api.telemat.EveningHours
import io.element.android.libraries.matrix.api.telemat.Focus
import io.element.android.libraries.matrix.api.telemat.NotifyHours
import io.element.android.libraries.matrix.api.telemat.describeUntil
import io.element.android.libraries.matrix.api.telemat.focusOptions
import io.element.android.libraries.matrix.ui.scheduled.TimePickerDialog
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** Three times a day was the best for people's stress and attention, better than every hour or never (Fitz et al., 2019). */
private val DIGESTS = listOf(
    "At once" to emptyList(),
    "Three times a day" to listOf("09:00", "15:00", "21:00"),
    "Once a day" to listOf("20:00"),
)

/** What makes the app quieter, each part on its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalmSheet(
    settings: AccountSettings,
    hasFavorites: suspend () -> Boolean,
    onDismiss: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val values by settings.flow.collectAsState()
    val state = LocalCalm.current
    val canFocus by produceState(true) { value = hasFavorites() }
    var hasFailed by remember { mutableStateOf(false) }
    val calm = values.calm

    fun save(edit: (CalmSetting) -> CalmSetting) {
        coroutineScope.launch { hasFailed = settings.changeCalm(edit).isFailure }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(text = "Calm", style = ElementTheme.typography.fontHeadingSmMedium)
            Text(
                text = if (hasFailed) "Couldn't save it. Check your connection and try again." else "On all your devices.",
                style = ElementTheme.typography.fontBodyMdRegular,
                color = if (hasFailed) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textSecondary,
            )
        }
        Section(
            title = "Focus",
            about = if (canFocus || state.isFocused) {
                "Only your favourite chats are listed and notify. Calls still ring, and nothing is lost: the others are back when it ends."
            } else {
                "Only your favourite chats are listed and notify. First mark the chats you want to keep as favourites, in their menus."
            },
        )
        if (state.isFocused) {
            Chips(listOf("On ${describeUntil(state.focusUntil)}. End it"), isSelected = { true }) { save { it.copy(focus = Focus()) } }
        } else if (canFocus) {
            val options = focusOptions(LocalDateTime.now())
            Chips(options.map { it.first }, isSelected = { false }) { index ->
                save { it.copy(focus = Focus(isOn = true, until = options[index].second)) }
            }
        }
        Section(
            title = "Groups and channels",
            about = "When they notify. People who write to you, mentions and calls always come at once." +
                if (calm.digest.isEmpty()) "" else " One notification for all the others, at ${calm.digest.joinToString()}.",
        )
        Chips(DIGESTS.map { it.first }, isSelected = { DIGESTS[it].second == calm.digest }) { index ->
            save { it.copy(digest = DIGESTS[index].second) }
        }
        Section(title = "Evening", about = "Warmer colours, and dots instead of numbers, every day at these times.")
        Switch("Evening mode", calm.evening != null) { isOn -> save { it.copy(evening = if (isOn) EveningHours() else null) } }
        calm.evening?.let { evening ->
            TimeItem("From", evening.from) { time -> save { it.copy(evening = evening.copy(from = time)) } }
            TimeItem("To", evening.to) { time -> save { it.copy(evening = evening.copy(to = time)) } }
        }
        Section(title = "Chat list", about = null)
        Switch("Dots instead of unread numbers", calm.dots) { isOn -> save { it.copy(dots = isOn) } }
        Switch("Names only, without messages", calm.hidePreviews) { isOn -> save { it.copy(hidePreviews = isOn) } }
        Spacer(modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun Section(title: String, about: String?) = Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp)) {
    Text(
        text = title,
        style = ElementTheme.typography.fontBodyLgMedium,
        modifier = Modifier.semantics { heading() },
    )
    if (about != null) {
        Text(
            text = about,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(labels: List<String>, isSelected: (Int) -> Boolean, onClick: (Int) -> Unit) = FlowRow(
    modifier = Modifier.padding(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    labels.forEachIndexed { index, label ->
        FilterChip(selected = isSelected(index), onClick = { onClick(index) }, label = { Text(label) })
    }
}

@Composable
private fun Switch(label: String, isOn: Boolean, onChange: (Boolean) -> Unit) = ListItem(
    content = { Text(label) },
    trailingContent = ListItemContent.Switch(checked = isOn),
    onClick = { onChange(!isOn) },
)

@Composable
private fun TimeItem(label: String, time: String, onChange: (String) -> Unit) {
    var isPicking by remember { mutableStateOf(false) }
    ListItem(
        content = { Text(label) },
        trailingContent = ListItemContent.Text(time),
        onClick = { isPicking = true },
    )
    if (isPicking) {
        val minutes = NotifyHours.toMinutes(time)
        TimePickerDialog(
            hour = minutes / 60,
            minute = minutes % 60,
            onPick = { hour, minute ->
                isPicking = false
                onChange(NotifyHours.toTime(hour, minute))
            },
            onDismiss = { isPicking = false },
        )
    }
}
