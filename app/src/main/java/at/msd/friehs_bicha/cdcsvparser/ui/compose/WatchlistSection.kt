package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.Backtest
import at.msd.friehs_bicha.cdcsvparser.app.WatchItemLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID

/**
 * The Holdings "Watchlist" tab: coins and tickers the user follows (core
 * sheet kind `W`), each with its latest close and the change since it was
 * added; tapping one - or the backtest button - opens the "what if I had
 * bought" calculator.
 */
@Composable
fun WatchlistSection() {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<WatchItemLine>>(emptyList()) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var backtest by remember { mutableStateOf<String?>(null) }
    val history = PriceHistoryPass.history.value

    LaunchedEffect(reloadKey) {
        items = withContext(Dispatchers.IO) { CoreService.sheetLines(WatchItemLine.KIND) }
            .mapNotNull { WatchItemLine.parse(it) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.watchlist_title), style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_add))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.watchlist_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (items.isEmpty()) {
            Text(
                stringResource(R.string.watchlist_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items.forEach { item ->
            WatchRow(
                item = item,
                history = history,
                onClick = { backtest = item.symbol },
                onDelete = {
                    scope.launch {
                        withContext(Dispatchers.IO) { CoreService.sheetDeleteEntry(WatchItemLine.KIND + item.id) }
                        reloadKey++
                    }
                },
            )
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { backtest = "" }, modifier = Modifier.a11yTarget()) {
            Text(stringResource(R.string.backtest_open))
        }
    }

    if (adding) {
        WatchAddDialog(
            onDismiss = { adding = false },
            onAdd = { symbol, onRejected ->
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        CoreService.sheetUpsert(WatchItemLine.buildLine(UUID.randomUUID().toString(), symbol, LocalDate.now()))
                    }
                    if (ok) {
                        adding = false
                        reloadKey++
                    } else {
                        onRejected()
                    }
                }
            },
        )
    }
    backtest?.let { symbol -> BacktestDialog(initialSymbol = symbol, history = history, onDismiss = { backtest = null }) }
}

@Composable
private fun WatchRow(
    item: WatchItemLine,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val days = (LocalDate.now().toEpochDay() - item.added.toEpochDay() + 8).toInt().coerceAtLeast(8)
    val closes by produceState<List<Pair<Long, Double>>?>(null, item.symbol, history) {
        value = benchmarkPrices(item.symbol, history, days)
    }
    val last = closes?.lastOrNull { it.second > 0.0 }?.second
    val change = closes?.let { Backtest.changeSince(item.added, it) }
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.symbol, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = change?.let {
                        stringResource(R.string.watchlist_since, percent(it), item.added.format(dateFormat))
                    } ?: stringResource(R.string.watchlist_no_price),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (last != null) {
                Text(StringHelper.formatAmountToString(last, if (last < 1.0) 4 else 2), style = MaterialTheme.typography.bodyLarge)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.watchlist_remove, item.symbol))
            }
        }
    }
}

@Composable
private fun WatchAddDialog(onDismiss: () -> Unit, onAdd: (String, () -> Unit) -> Unit) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.watchlist_add_title)) },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.watchlist_symbol)) },
                    singleLine = true,
                    isError = invalid,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                if (invalid) {
                    Text(
                        stringResource(R.string.watchlist_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val symbol = ChartBenchmark.normalize(text)
                if (symbol == null) invalid = true else onAdd(symbol) { invalid = true }
            }) { Text(stringResource(R.string.assets_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.assets_cancel)) } },
    )
}

/**
 * The backtest calculator: an amount bought into [initialSymbol] (editable)
 * on a chosen day, valued at the latest close, next to the portfolio's own
 * time-weighted return over the same window (core-computed).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BacktestDialog(
    initialSymbol: String,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    onDismiss: () -> Unit,
) {
    var symbolText by remember { mutableStateOf(initialSymbol) }
    var amountText by remember { mutableStateOf("1000") }
    var day by remember { mutableStateOf(LocalDate.now().minusYears(1)) }
    var picking by remember { mutableStateOf(false) }
    val symbol = ChartBenchmark.normalize(symbolText)
    val amount = amountText.replace(',', '.').trim().toDoubleOrNull()
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM) }

    val closes by produceState<List<Pair<Long, Double>>?>(null, symbol, day, history) {
        value = null
        if (symbol != null) {
            val days = (LocalDate.now().toEpochDay() - day.toEpochDay() + 8).toInt().coerceAtLeast(8)
            value = benchmarkPrices(symbol, history, days)
        }
    }
    val portfolio by produceState<ReturnsMetrics?>(null, day, history) {
        value = withContext(Dispatchers.IO) { portfolioReturnSince(day, history) }
    }
    val result = closes?.let { c -> amount?.let { Backtest.run(it, day, c) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backtest_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = symbolText,
                    onValueChange = { symbolText = it },
                    label = { Text(stringResource(R.string.watchlist_symbol)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
                TextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.backtest_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedButton(onClick = { picking = true }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.backtest_date, day.format(dateFormat)))
                }
                when {
                    symbol == null || amount == null -> Unit
                    closes == null -> Text(
                        stringResource(R.string.benchmark_loading, symbol),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    result == null -> Text(
                        stringResource(R.string.backtest_no_data, symbol),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    else -> {
                        Text(
                            stringResource(
                                R.string.backtest_value,
                                StringHelper.formatAmountToString(result.valueEur),
                                StringHelper.formatAmountToString(result.profitEur, 2, "€", true),
                                percent(result.change),
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(
                                R.string.backtest_bought_at,
                                StringHelper.formatAmountToString(result.buyPrice, if (result.buyPrice < 1.0) 4 else 2),
                                result.buyDay.format(dateFormat),
                                StringHelper.formatAmountToString(result.lastPrice, if (result.lastPrice < 1.0) 4 else 2),
                                result.lastDay.format(dateFormat),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val twr = portfolio?.twrAbsolute
                Text(
                    text = if (twr != null) {
                        stringResource(R.string.backtest_portfolio, percent(twr))
                    } else {
                        stringResource(R.string.backtest_portfolio_none)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )

    if (picking) {
        val today = LocalDate.now()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = utcDateMillis(day),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcDateOf(utcTimeMillis) < today
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = utcDateOf(it) }
                    picking = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.assets_cancel)) } },
        ) { DatePicker(state = state) }
    }
}

/** Fraction -> "+21.00 %" (the house's trend format). */
private fun percent(v: Double): String = StringHelper.formatAmountToString(v * 100.0, 2, "%", true)

/**
 * The portfolio's own TWR from [day] to today: the net-worth return series
 * (same pricing as the Returns block) cut at [day], through the core metric.
 * null = no series yet; a window under 30 days comes back marked.
 */
private suspend fun portfolioReturnSince(
    day: LocalDate,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
): ReturnsMetrics? {
    val series = Core.chartSeriesFeed.value ?: return null
    val currencies = parseWalletSeries(series.wallet).keys.toList()
    if (currencies.isEmpty()) return null
    val priced = ReturnSeriesBuilder.build(
        walletSeries = series.wallet,
        history = history.mapValues { it.value.points },
        livePrices = AssetValue.getInstance().getPricesFromCache(currencies),
        today = LocalDate.now(),
    )
    val from = day.toString()
    // ISO dates compare as strings; the first kept line opens the window.
    val window = priced.lines.filter { it.split(';')[1] >= from }
    if (window.isEmpty()) return null
    return ReturnsMetrics.fromLines(CoreService.returnMetrics(window))
}
