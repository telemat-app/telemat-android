/*
 * Copyright (c) 2026 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.scheduled

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.Surface
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessage
import io.element.android.libraries.matrix.api.scheduled.ScheduledMessagesService
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.delay

/** When a scheduled message is sent, as "today at 20:00", "tomorrow at 09:00" or "12 Dec at 09:00". */
@Composable
fun formatSendAt(sendAtMillis: Long): String {
    val context = LocalContext.current
    val time = DateFormat.getTimeFormat(context).format(sendAtMillis)
    val day = when {
        DateUtils.isToday(sendAtMillis) -> "today"
        DateUtils.isToday(sendAtMillis - DateUtils.DAY_IN_MILLIS) -> "tomorrow"
        else -> DateUtils.formatDateTime(context, sendAtMillis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
    return "$day at $time"
}

/** The next time it's this hour, at least a few minutes from now. */
private fun nextAt(hour: Int): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, hour)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    if (timeInMillis < System.currentTimeMillis() + 5 * DateUtils.MINUTE_IN_MILLIS) add(Calendar.DAY_OF_YEAR, 1)
}.timeInMillis

/** The times offered, the default first: the nearest 8 in the morning, today's before it. */
private fun presets(): List<Pair<String, Long>> {
    val morning = nextAt(8)
    val evening = nextAt(20)
    val inAnHour = System.currentTimeMillis() + DateUtils.HOUR_IN_MILLIS
    return listOf(
        (if (DateUtils.isToday(morning)) "This morning" else "Tomorrow morning") to morning,
        "In 1 hour" to inAnHour - inAnHour % DateUtils.MINUTE_IN_MILLIS,
        (if (DateUtils.isToday(evening)) "This evening" else "Tomorrow evening") to evening,
    )
}

/**
 * Picks when to send a message: a preset, whose date and time can then be corrected. Starts from [initial], the time a
 * scheduled message has already, or the nearest morning.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleMessageSheet(
    onSchedule: (sendAtMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    initial: Long? = null,
) {
    val context = LocalContext.current
    val presets = remember { presets() }
    var sendAt by rememberSaveable { mutableLongStateOf(initial ?: presets.first().second) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        scrollable = true,
        // The button is at the bottom.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Text(
            text = "Schedule message",
            style = ElementTheme.typography.fontHeadingSmMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        presets.forEach { (label, time) ->
            ListItem(
                leadingContent = ListItemContent.RadioButton(selected = sendAt == time),
                supportingContent = { Text(formatSendAt(time)) },
                onClick = { sendAt = time },
            ) { Text(label) }
        }
        ListItem(
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Calendar())),
            trailingContent = ListItemContent.Text(
                DateUtils.formatDateTime(
                    context,
                    sendAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL,
                )
            ),
            onClick = { pickDate = true },
        ) { Text("Date") }
        ListItem(
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Time())),
            trailingContent = ListItemContent.Text(DateFormat.getTimeFormat(context).format(sendAt)),
            onClick = { pickTime = true },
        ) { Text("Time") }
        val valid = sendAt > System.currentTimeMillis()
        Button(
            text = if (valid) "Send ${formatSendAt(sendAt)}" else "Pick a time in the future",
            enabled = valid,
            onClick = { if (sendAt > System.currentTimeMillis()) onSchedule(sendAt) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        )
    }
    if (pickDate) {
        // The date picker's days are midnights UTC; the time is the phone's.
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = sendAt + TimeZone.getDefault().getOffset(sendAt),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= System.currentTimeMillis() - DateUtils.DAY_IN_MILLIS
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(text = "OK", onClick = {
                    dateState.selectedDateMillis?.let { picked ->
                        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = picked }
                        sendAt = Calendar.getInstance().apply {
                            timeInMillis = sendAt
                            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
                        }.timeInMillis
                    }
                    pickDate = false
                })
            },
            dismissButton = { TextButton(text = "Cancel", onClick = { pickDate = false }) },
        ) {
            DatePicker(state = dateState)
        }
    }
    if (pickTime) {
        val picked = remember { Calendar.getInstance().apply { timeInMillis = sendAt } }
        val timeState = rememberTimePickerState(
            initialHour = picked.get(Calendar.HOUR_OF_DAY),
            initialMinute = picked.get(Calendar.MINUTE),
            is24Hour = DateFormat.is24HourFormat(context),
        )
        Dialog(onDismissRequest = { pickTime = false }) {
            Surface(shape = RoundedCornerShape(28.dp)) {
                Column(modifier = Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TimePicker(
                        state = timeState,
                        // By default the part that isn't being changed is the one that stands out.
                        colors = TimePickerDefaults.colors(
                            timeSelectorSelectedContainerColor = ElementTheme.colors.bgActionPrimaryRest,
                            timeSelectorSelectedContentColor = ElementTheme.colors.textOnSolidPrimary,
                        ),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(text = "Cancel", onClick = { pickTime = false })
                        TextButton(text = "OK", onClick = {
                            sendAt = Calendar.getInstance().apply {
                                timeInMillis = sendAt
                                set(Calendar.HOUR_OF_DAY, timeState.hour)
                                set(Calendar.MINUTE, timeState.minute)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            pickTime = false
                        })
                    }
                }
            }
        }
    }
}

/** Changes a scheduled message's text, and its time with the same sheet it was scheduled with. */
@Composable
fun EditScheduledMessageDialog(
    message: ScheduledMessage,
    onSave: (body: String, sendAtMillis: Long) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Edit scheduled message",
) {
    val text = rememberTextFieldState(message.body.orEmpty())
    var sendAt by remember { mutableLongStateOf(message.sendAtMillis) }
    var pickTime by remember { mutableStateOf(false) }
    if (pickTime) {
        ScheduleMessageSheet(
            onSchedule = {
                sendAt = it
                pickTime = false
            },
            onDismiss = { pickTime = false },
            initial = sendAt,
        )
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp)) {
            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = title, style = ElementTheme.typography.fontHeadingSmMedium)
                TextField(
                    state = text,
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 8),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { pickTime = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = CompoundIcons.Time(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Sends ${formatSendAt(sendAt)}",
                        style = ElementTheme.typography.fontBodyMdRegular,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    Text(text = "Change", style = ElementTheme.typography.fontBodyMdMedium, color = ElementTheme.colors.textActionAccent)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(text = "Cancel", onClick = onDismiss)
                    val body = text.text.toString().trim()
                    TextButton(
                        text = "Save",
                        enabled = body.isNotEmpty() && (body != message.body || sendAt != message.sendAtMillis),
                        onClick = { onSave(body, sendAt) },
                    )
                }
            }
        }
    }
}

/** Every scheduled message, soonest first, up to date: read again once the next one has been sent. */
@Composable
fun rememberScheduledMessages(service: ScheduledMessagesService): List<ScheduledMessage> {
    val messages by service.messages.collectAsState()
    LaunchedEffect(Unit) { service.refresh() }
    LaunchedEffect(messages) {
        val next = messages.firstOrNull() ?: return@LaunchedEffect
        var soonest = 1_000L
        while (true) {
            delay((next.sendAtMillis - System.currentTimeMillis() + 2_000L).coerceIn(soonest, 60 * 60 * 1000L))
            service.refresh()
            // Late, or the refresh failed: again in a while.
            soonest = 30_000L
        }
    }
    return messages
}
