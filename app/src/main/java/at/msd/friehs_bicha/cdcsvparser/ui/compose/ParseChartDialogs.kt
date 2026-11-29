package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.mikephil.charting.data.Entry
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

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
        title = { Text(stringResource(R.string.chart_values_title)) },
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
                                text = formatAmountToString(p.value),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(android.R.string.ok))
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
        title = { Text(stringResource(R.string.range_custom)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { pickingStart = true },
                    modifier = Modifier.fillMaxWidth().a11yTarget(),
                ) {
                    Text(stringResource(R.string.range_start))
                    Spacer(Modifier.width(8.dp))
                    Text(shortDate(start))
                }
                OutlinedButton(
                    onClick = { pickingEnd = true },
                    modifier = Modifier.fillMaxWidth().a11yTarget(),
                ) {
                    Text(stringResource(R.string.range_end))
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
                Text(stringResource(R.string.range_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.range_cancel))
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
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingStart = false }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.range_cancel))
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
                ) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingEnd = false }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.range_cancel))
                }
            },
        ) { DatePicker(state = state) }
    }
}

/** M3 DatePicker dates are UTC-midnight epoch millis. */
internal fun utcDateMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun utcDateOf(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** Entries with GLOBAL x positions (index-in-[points] + [offset]) so the
 *  dashed/solid split keeps the x-axis and the label formatter aligned. */
internal fun entriesOf(points: List<ChartPoint>, offset: Int): ArrayList<Entry> =
    ArrayList<Entry>(points.size).apply {
        points.forEachIndexed { index, point ->
            add(Entry((index + offset).toFloat(), point.value.toFloat()))
        }
    }

/**
 * 021: the series-row segment chip - a rest-state replica of M3's
 * [SegmentedButton] WITHOUT its built-in weight(1f): a scrollable Row
 * distributes only its MIN size to weighted children (0 px unless the Row
 * declares a width), which collapsed every M3 chip to a zero-width sliver,
 * and the M3 row's own intrinsic sizing inflates them instead. The visible
 * contract is copied from the M3 component - 18 dp icon slot + 8 dp icon
 * gap (slot always present, so the chip width does not jump with the
 * selection state), `labelLarge` typography (OutlinedSegmentedButtonTokens),
 * TextButton content padding, 64x40 dp min size, and the M3 colors/border
 * via [SegmentedButtonDefaults] - so each chip is pixel-identical to the
 * frame/range rows' chips at rest; only the check icon's fade/slide select
 * animation is not reproduced.
 */
@Composable
internal fun SeriesChip(
    selected: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    enabled: Boolean = true,
    label: String,
    a11yLabel: String? = null,
) {
    // M3's SegmentedButtonColors state accessors are internal; resolve the
    // same token values directly (M3 1.4 OutlinedSegmentedButtonTokens:
    // selected = secondary container on secondary container, unselected =
    // transparent on surface, borders = outline, disabled label 0.38 and
    // disabled outline 0.12 alpha). The selection FILL and the check ride
    // the critically damped effect spring (color never overshoots) and the
    // chip body gets the spatial selection pop - both static under
    // reduce motion.
    val colorScheme = MaterialTheme.colorScheme
    val contentColor = when {
        !enabled -> colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> colorScheme.onSecondaryContainer
        else -> colorScheme.onSurface
    }
    val borderColor =
        if (enabled) colorScheme.outline else colorScheme.outline.copy(alpha = 0.12f)
    val reduceMotion = rememberReduceMotion()
    val fill = remember { Animatable(if (selected || !enabled) 1f else 0f) }
    LaunchedEffect(selected, enabled, reduceMotion) {
        val target = if (selected || !enabled) 1f else 0f
        if (reduceMotion) fill.snapTo(target) else fill.animateTo(target, Motion.effectSpring)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = colorScheme.secondaryContainer.copy(alpha = fill.value),
        contentColor = contentColor,
        border = SegmentedButtonDefaults.borderStroke(borderColor),
        modifier = Modifier
            .defaultMinSize(
                minWidth = ButtonDefaults.MinWidth,
                minHeight = ButtonDefaults.MinHeight,
            )
            .a11yTarget()
            .selectionPopModifier(selected)
            .semantics { role = Role.RadioButton },
    ) {
        Row(
            modifier = Modifier.padding(SegmentedButtonDefaults.ContentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier
                        .size(SegmentedButtonDefaults.IconSize)
                        .alpha(fill.value),
                )
            } else {
                Spacer(Modifier.size(SegmentedButtonDefaults.IconSize))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                modifier = if (a11yLabel != null) {
                    // The glyph is language-neutral; expose the localised
                    // name to accessibility instead.
                    Modifier.semantics { contentDescription = a11yLabel }
                } else {
                    Modifier
                },
            )
        }
    }
}
