package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_reset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_range_end
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_range_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_values_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_apply
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_custom
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.selectionPopModifier
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

/**
 * The chart's non-graphical data path: every point the panel currently
 * draws, as a scrollable label + value list (same dialog mechanism as the
 * range dialog - no new screen). Section per visible series.
 */
@Composable
internal fun ChartValuesDialog(
    series: List<ChartValueSeries>,
    timeFrame: TimeFrame,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.chart_values_title)) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp),
            ) {
                series.forEach { s ->
                    item(key = "header:${s.label}") {
                        Text(
                            text = s.label,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                        )
                    }
                    items(s.points) { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = bucketLabel(p.key, timeFrame),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = formatAmountToString(p.value, 2, DisplayCurrency.symbol),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.rowValue(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.ok))
            }
        },
    )
}

/**
 * The custom date range. Two M3 date pickers (start, end);
 * nothing before the first activity day or after today is pickable, and
 * end is clamped to >= start.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartRangeDialog(
    today: LocalDate,
    minDate: LocalDate,
    initial: Pair<LocalDate, LocalDate>?,
    onDismiss: () -> Unit,
    onApply: (Pair<LocalDate, LocalDate>) -> Unit,
) {
    var start by remember { mutableStateOf(initial?.first ?: minDate) }
    var end by remember { mutableStateOf(initial?.second ?: today) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.range_custom)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { pickingStart = true },
                    modifier = Modifier.fillMaxWidth().a11yTarget(),
                ) {
                    Text(stringResource(Res.string.chart_range_start))
                    Spacer(Modifier.width(8.dp))
                    Text(shortDate(start))
                }
                OutlinedButton(
                    onClick = { pickingEnd = true },
                    modifier = Modifier.fillMaxWidth().a11yTarget(),
                ) {
                    Text(stringResource(Res.string.chart_range_end))
                    Spacer(Modifier.width(8.dp))
                    Text(shortDate(end))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onApply(start to end.coerceAtLeast(start)) },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(Res.string.range_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )

    if (pickingStart) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = utcDateMillis(start),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    utcDateOf(utcTimeMillis) in minDate..today
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingStart = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let {
                            start = utcDateOf(it)
                            if (end < start) end = start
                        }
                        pickingStart = false
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        ) { DatePicker(state = state) }
    }

    if (pickingEnd) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = utcDateMillis(end),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    utcDateOf(utcTimeMillis) in start..today
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingEnd = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { end = utcDateOf(it) }
                        pickingEnd = false
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingEnd = false }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        ) { DatePicker(state = state) }
    }
}

/** The day the net worth's change counts from; "reset" = the shown range's start again. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChartStartDialog(
    today: LocalDate,
    minDate: LocalDate,
    initial: LocalDate?,
    onDismiss: () -> Unit,
    onApply: (LocalDate?) -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.let(::utcDateMillis),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcDateOf(utcTimeMillis) in minDate..today
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onApply(utcDateOf(it)) } },
                enabled = state.selectedDateMillis != null,
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = {
            TextButton(onClick = { onApply(null) }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.fire_reset))
            }
        },
    ) { DatePicker(state = state) }
}

/** M3 DatePicker dates are UTC-midnight epoch millis. */
internal fun utcDateMillis(date: LocalDate): Long =
    date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

internal fun utcDateOf(millis: Long): LocalDate =
    Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.UTC).date

/**
 * One choice chip of the chart panel's rows (series, range, wallet scope,
 * spend scope): an M3 [FilterChip] with the check as leading icon while
 * selected and the selection pop. The library gives it the 48 dp touch
 * target; a floor of its own would only draw it taller. [a11yLabel]
 * replaces the announced name when the visible label is a glyph.
 */
@Composable
internal fun PanelChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    enabled: Boolean = true,
    a11yLabel: String? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = {
            Text(
                text = label,
                modifier = if (a11yLabel != null) {
                    Modifier.semantics { contentDescription = a11yLabel }
                } else {
                    Modifier
                },
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
        modifier = Modifier.selectionPopModifier(selected),
    )
}
