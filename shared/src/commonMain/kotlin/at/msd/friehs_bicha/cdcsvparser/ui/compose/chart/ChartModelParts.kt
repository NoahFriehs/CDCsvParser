package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.ForeignCash
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.NetWorthInputs
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.NetWorthLine
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.intradayNetWorthSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.netWorthSeries
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** The net-worth line's inputs of one post: [rows] = the bank balances and the sheet's snapshot lines. */
internal fun netWorthInputsOf(walletData: Map<String, List<WalletDay>>, rows: Pair<List<String>, List<String>>): NetWorthInputs {
    val snapshot = rows.second.firstNotNullOfOrNull { NetWorthSnapshot.parse(it) }
    return NetWorthInputs(
        eurCash = walletData["EUR"].orEmpty(),
        bank = BankSummary.parseSeries(rows.first),
        sheetLines = rows.second,
        sheetEmpty = snapshot == null || (snapshot.nonFinancialEur == 0.0 && snapshot.liabilitiesEur == 0.0),
        foreignCash = walletData.filterKeys { it != "EUR" && FiatCash.isFiat(it) }.let { days ->
            ForeignCash(days, days.keys.mapNotNull { code -> FiatCash.dailyEur(code)?.let { code to it } }.toMap())
        },
    )
}

/** The net-worth line of a daily or coarser [frame] over the portfolio's [stock]. */
internal fun NetWorthInputs.line(stock: HistoricalSeries, frame: TimeFrame, today: LocalDate): NetWorthLine =
    netWorthSeries(
        value = stock.value,
        eurCash = eurCash,
        bank = bank,
        sheetLines = sheetLines,
        sheetEmpty = sheetEmpty,
        frame = frame,
        today = today,
        estimatedValue = stock.estimatedCount,
        foreignCash = foreignCash,
    )

/** Every line of the current frame, in EUR. [subDaily] = the core's spent and wallet rows of an intraday frame. */
internal fun chartLinesOf(
    timeFrame: TimeFrame,
    invested: List<DailyPoint>,
    historical: HistoricalSeries,
    subDaily: Pair<List<String>, List<String>>?,
    transfers: List<MovedCoins>,
    aggregateWallets: Map<String, List<WalletDay>>,
    intraday: Map<String, IntradayHistory.IntradayData>,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    currentPrices: Map<String, Double>,
    nowTsSec: Long,
    window: LongRange?,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
    spentCumulative: Boolean,
    spentKnown: Boolean,
    spending: List<DailyPoint>,
    netWorthInputs: NetWorthInputs?,
    netWorth: NetWorthLine?,
    today: LocalDate,
): Map<ChartSeries, Pair<List<ChartPoint>, Int>> {
    val sub = subDaily
    // The ledger's sub-daily cost plus the uncosted transfer legs, as on the daily frames.
    val subSpent = sub?.first?.let { withTransferFlow(it, transfers, sub.second, window?.first ?: 0L) }
    val frame = timeFrame.intradayFrame
    val intradayStock = if (frame == null || sub == null || subSpent == null || window == null) {
        null
    } else {
        intradaySeries(
            subSpentRows = subSpent,
            // The daily twin's wallets: the chosen part, never the EUR
            // buffer line.
            subWalletRows = sub.second.filter { it.substringBefore(';') in aggregateWallets },
            intraday = intraday.mapValues { it.value.points },
            daily = history.mapValues { it.value.points },
            livePrices = currentPrices,
            nowTsSec = nowTsSec,
            frame = frame,
            windowStart = window.first,
            windowEnd = window.last,
        )
    }
    return aggregateFrameSeries(
        timeFrame = timeFrame,
        aggregateInvested = denseSpending(invested, today),
        historical = historical,
        intradayStock = intradayStock,
        subSpentRows = subSpent,
        window = window,
        nowTsSec = nowTsSec,
        rangeStart = rangeStart,
        rangeEnd = rangeEnd,
        spentCumulative = spentCumulative,
        spentKnown = spentKnown,
    ).let { m ->
        if (spending.isEmpty() || frame != null) m
        else m + (ChartSeries.SPENT to (spendingLine(spending, timeFrame, spentCumulative, rangeStart, rangeEnd) to 0))
    }.let { m ->
        val inputs = netWorthInputs
        val line = netWorth
        when {
            intradayStock != null && inputs != null -> {
                val slots = intradayNetWorthSeries(
                    value = intradayStock.value,
                    eurCash = inputs.eurCash,
                    bank = inputs.bank,
                    sheetLines = inputs.sheetLines,
                    sheetEmpty = inputs.sheetEmpty,
                    estimatedValue = intradayStock.estimatedCount,
                    foreignCash = inputs.foreignCash,
                )
                if (slots.points.isEmpty()) m else m + (ChartSeries.NET_WORTH to (slots.points to slots.dashedCount))
            }
            line == null || line.points.isEmpty() -> m
            else -> m + (ChartSeries.NET_WORTH to limitRange(line.points, line.dashedCount, timeFrame, rangeStart, rangeEnd))
        }
    }
}

/** Every line per day over the whole history, in EUR, flows as each day's own. */
internal fun dayLinesOf(
    stock: HistoricalSeries,
    invested: List<DailyPoint>,
    spending: List<DailyPoint>,
    spentKnown: Boolean,
    netWorthInputs: NetWorthInputs?,
    today: LocalDate,
): Map<ChartSeries, Pair<List<ChartPoint>, Int>> {
    val lines = aggregateFrameSeries(
        timeFrame = TimeFrame.DAY,
        aggregateInvested = denseSpending(invested, today),
        historical = stock,
        intradayStock = null,
        subSpentRows = null,
        window = null,
        nowTsSec = 0L,
        rangeStart = null,
        rangeEnd = null,
        spentCumulative = false,
        spentKnown = spentKnown,
    ).toMutableMap()
    if (spending.isNotEmpty()) lines[ChartSeries.SPENT] = spendingLine(spending, TimeFrame.DAY, false, null, null) to 0
    netWorthInputs?.let { inputs ->
        val line = inputs.line(stock, TimeFrame.DAY, today)
        lines[ChartSeries.NET_WORTH] = line.points to line.estimatedCount
    }
    return lines
}

/** The benchmark as drawn; [line] = one value per point of the VALUE line, null while there is none. */
internal class BenchmarkState(val line: List<Double?>?, val change: Double?, val loading: Boolean)

/** The chosen benchmark next to the VALUE line; [allowed] = that line is on screen, on a daily or coarser frame. */
@Composable
internal fun rememberBenchmark(
    allowed: Boolean,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    firstActivity: LocalDate,
    today: LocalDate,
    frameEur: Map<ChartSeries, Pair<List<ChartPoint>, Int>>,
    dailyValue: Pair<List<ChartPoint>, Int>?,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
    timeFrame: TimeFrame,
    display: DisplayCurrency.State,
    intraday: Map<String, IntradayHistory.IntradayData>,
): BenchmarkState {
    val benchmark = BenchmarkChoice.symbol
    val benchmarkKind = BenchmarkChoice.kind
    val benchmarkDays = (today.toEpochDays() - firstActivity.toEpochDays() + 1).toInt().coerceAtLeast(1)
    // Keyed on the benchmark's own series, not the whole map: every pass
    // publish replaces the map, and a stock ticker (never in the pass)
    // would be re-resolved on each one.
    val picked = Instrument(benchmark, benchmarkKind)
    // Named after symbol and kind (SUI the coin, SUI the share): while the next one loads, the old closes must not stand under the new name.
    val benchmarkRead by produceState<Pair<Instrument, List<Pair<Long, Double>>?>?>(null, benchmark, benchmarkKind, history[benchmark], allowed) {
        value = if (benchmark.isEmpty() || !allowed) null else picked to benchmarkPrices(benchmark, history, benchmarkDays, benchmarkKind)
    }
    val benchmarkDaily = benchmarkRead?.takeIf { it.first == picked }?.second
    // No closes: a coin can still arrive with the running pass, a ticker has had its answer.
    val benchmarkLoading = benchmarkDaily == null &&
        (benchmarkRead?.first != picked || !ChartBenchmark.looksLikeStock(benchmark) && PriceHistoryPass.running.value)
    val (valuePoints, valueEstimated) = frameEur[ChartSeries.VALUE] ?: (emptyList<ChartPoint>() to 0)
    val profitPoints = frameEur[ChartSeries.PL]?.first.orEmpty()
    val fine = benchmarkIntraday(benchmark, benchmarkKind, intraday)
    // Below a day the leading part is "estimated" when one held coin has no fine prices: no reason to hide the comparison.
    val estimatedCount = if (timeFrame.intradayFrame == null) valueEstimated else 0
    // The line and the benchmark's own change; off the main thread: a day grid over years is thousands of buckets.
    val benchmarkDrawn by produceState<Pair<List<Double?>, Double?>?>(
        null, valuePoints, profitPoints, benchmarkDaily, dailyValue, rangeStart, rangeEnd, timeFrame, allowed, display, fine,
    ) {
        val daily = benchmarkDaily
        value = if (!allowed || daily == null) {
            null
        } else {
            withContext(Dispatchers.Default) {
                val line = ChartBenchmark.line(valuePoints, daily, timeFrame, profitPoints, estimatedCount, fine)
                // Drawn next to the portfolio: each bucket at its own day's rate, like that line.
                val shown = line.mapIndexed { i, eur ->
                    eur?.let { listOf(ChartPoint(valuePoints[i].key, it)).inDisplayCurrency().single().value }
                }
                shown to dailyValue?.let { ChartBenchmark.change(it, daily, rangeStart, rangeEnd) }
            }
        }
    }
    // The views index it by point: a line of the previous range must not meet the new points.
    val benchmarkLine = benchmarkDrawn?.first?.takeIf { it.size == valuePoints.size }
    return BenchmarkState(benchmarkLine, benchmarkDrawn?.second, benchmarkLoading)
}
