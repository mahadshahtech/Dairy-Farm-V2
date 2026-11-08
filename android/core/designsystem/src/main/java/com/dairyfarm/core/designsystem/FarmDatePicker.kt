package com.dairyfarm.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Reusable calendar date field. Value is always YYYY-MM-DD (business / farm calendar).
 * Does not edit system audit timestamps — only the selected business date.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FarmDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Date",
    /** When set, dates in these YYYY-MM months show a closed-period hint after selection. */
    closedYearMonths: Set<String> = emptySet(),
    /** Cap selectable dates at this UTC epoch day (inclusive). Null = no future cap. */
    maxDateEpochDay: Long? = null,
    enabled: Boolean = true,
    supportingText: String? = null,
) {
    var showDialog by remember { mutableStateOf(false) }
    val parsed = remember(value) {
        runCatching { LocalDate.parse(value) }.getOrNull()
    }
    val display = parsed?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) ?: value
    val yearMonth = value.take(7)
    val closedHint = if (yearMonth.length == 7 && yearMonth in closedYearMonths) {
        "This month is closed — viewing only; edits may be blocked."
    } else {
        null
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = DairyFarmColors.MutedText)
        Spacer(Modifier.height(DairyFarmSpacing.xxs))
        DairyFarmSurfaceCard(
            onClick = if (enabled) {{ showDialog = true }} else null,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DairyFarmSpacing.sm),
            ) {
                Icon(
                    Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f)) {
                    Text(display, style = MaterialTheme.typography.titleSmall)
                    Text(
                        value.ifBlank { "YYYY-MM-DD" },
                        style = MaterialTheme.typography.bodySmall,
                        color = DairyFarmColors.MutedText,
                    )
                }
            }
        }
        val hint = closedHint ?: supportingText
        if (!hint.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(hint, style = MaterialTheme.typography.labelSmall, color = DairyFarmColors.MutedText)
        }
    }

    if (showDialog) {
        val initialMillis = parsed
            ?.atStartOfDay(ZoneOffset.UTC)
            ?.toInstant()
            ?.toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    if (maxDateEpochDay == null) return true
                    val day = Instant.ofEpochMilli(utcTimeMillis)
                        .atZone(ZoneOffset.UTC)
                        .toLocalDate()
                        .toEpochDay()
                    return day <= maxDateEpochDay
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val millis = state.selectedDateMillis
                        if (millis != null) {
                            val ymd = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .toString()
                            onValueChange(ymd)
                        }
                        showDialog = false
                    },
                ) { Text("Select") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = state)
        }
    }
}
