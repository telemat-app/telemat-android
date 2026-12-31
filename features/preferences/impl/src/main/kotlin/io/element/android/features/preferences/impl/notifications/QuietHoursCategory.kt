/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.notifications

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferenceCategory
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.telemat.ALL_CHATS
import io.element.android.libraries.matrix.api.telemat.NotifyHours
import io.element.android.libraries.matrix.ui.scheduled.TimePickerDialog

/**
 * @param tab the space of the tab, or [ALL_CHATS].
 * @param hours null when it has none of its own.
 */
data class TabNotifyHours(val tab: String, val name: String, val hours: NotifyHours?)

/** When the chats of each tab notify. */
@Composable
internal fun QuietHoursCategory(tabs: List<TabNotifyHours>, onChange: (tab: String, hours: NotifyHours?) -> Unit) {
    if (tabs.isEmpty()) return
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val isAllSet = tabs.any { it.tab == ALL_CHATS && it.hours != null }
    PreferenceCategory(title = "Quiet hours") {
        Text(
            text = "When chats notify, on all your devices. A messenger with its own hours doesn't follow those of all chats. " +
                "Calls always ring, and messages still count as unread.",
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        tabs.forEach { (tab, name, hours) ->
            key(tab) {
                val isOpen = open == tab
                ListItem(
                    content = { Text(name) },
                    supportingContent = {
                        Text(hours?.describe() ?: if (tab != ALL_CHATS && isAllSet) "Like all chats" else "Always")
                    },
                    trailingContent = ListItemContent.Icon(
                        IconSource.Vector(if (isOpen) CompoundIcons.ChevronUp() else CompoundIcons.ChevronDown())
                    ),
                    onClick = { open = if (isOpen) null else tab },
                )
                AnimatedVisibility(visible = isOpen) {
                    HoursEditor(hours = hours, onChange = { onChange(tab, it) })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoursEditor(hours: NotifyHours?, onChange: (NotifyHours?) -> Unit) {
    Column(modifier = Modifier.padding(start = 16.dp)) {
        ListItem(
            content = { Text("Notify only at set times") },
            trailingContent = ListItemContent.Switch(checked = hours != null),
            onClick = { onChange(if (hours == null) NotifyHours() else null) },
        )
        if (hours != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                (1..7).forEach { day ->
                    val isOn = day in hours.days
                    FilterChip(
                        selected = isOn,
                        onClick = { onChange(hours.copy(days = if (isOn) hours.days - day else hours.days + day)) },
                        label = { Text(NotifyHours.dayName(day)) },
                    )
                }
            }
            TimeItem(label = "From", time = hours.from, onChange = { onChange(hours.copy(from = it)) })
            TimeItem(label = "To", time = hours.to, onChange = { onChange(hours.copy(to = it)) })
        }
    }
}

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
