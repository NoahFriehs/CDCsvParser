package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlinx.datetime.LocalDate

/**
 * The four series built on the core's daily lines, for the current frame, as (points, estimated
 * prefix): single mode just picks its own entry, "All" aligns and overlays
 * the visible ones. The invested flow comes from the daily core rows on the
 * daily frames (bucketed + ranged) and from the windowed sub-daily rows on
 * the intraday frames.
 *
 * @param subSpentRows the core's FULL-LEDGER sub-daily spent rows of an
 *        intraday frame; null = not loaded yet (no series)
 * @param window the visible intraday window; null = the narrowed window
 *        is empty (no series)
 */
fun aggregateFrameSeries(
    timeFrame: TimeFrame,
    aggregateInvested: List<DailyPoint>,
    historical: HistoricalSeries,
    intradayStock: HistoricalSeries?,
    subSpentRows: List<String>?,
    window: LongRange?,
    nowTsSec: Long,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
    spentCumulative: Boolean,
    /** false while a part's own spent is still loading: INVESTED and P/L are left out, not drawn wrong. */
    spentKnown: Boolean = true,
): Map<ChartSeries, Pair<List<ChartPoint>, Int>> {
    val m = LinkedHashMap<ChartSeries, Pair<List<ChartPoint>, Int>>()
    val frame = timeFrame.intradayFrame
    if (frame != null) {
        val win = window ?: return m
        val sub = subSpentRows ?: return m
        // The rows are the FULL-LEDGER flow: Σ ON re-shapes it into the
        // running total on the window grid (the pre-window slots carry in);
        // Σ OFF windows it to the visible span so the flow line keeps
        // showing only the window.
        m[ChartSeries.INVESTED] = if (spentCumulative) {
            intradaySpentCumulative(
                parseSubDailySpent(sub), nowTsSec, frame, win.first, win.last,
            ) to 0
        } else {
            windowedSpentFlow(
                parseSubDailySpent(sub), win.first, win.last, frame.windowSeconds.toLong(),
            ) to 0
        }
        if (intradayStock != null) {
            m[ChartSeries.VALUE] = intradayStock.value to intradayStock.estimatedCount
            m[ChartSeries.PL] = intradayStock.pl to intradayStock.estimatedCount
            m[ChartSeries.BONUS] = intradayStock.bonus to intradayStock.estimatedCount
        }
    } else {
        val est = historical.estimatedCount
        // Σ ON: prefix sum over the FULL-HISTORY buckets first, limit
        // afterwards - the first visible bucket carries all pre-window
        // spend (inception reference).
        val spentBuckets = bucketize(aggregateInvested, timeFrame, isFlow = true)
        m[ChartSeries.INVESTED] = limitRange(
            if (spentCumulative) cumulative(spentBuckets) else spentBuckets,
            0,
            timeFrame,
            rangeStart,
            rangeEnd,
        )
        m[ChartSeries.VALUE] = limitRange(historical.value, est, timeFrame, rangeStart, rangeEnd)
        m[ChartSeries.PL] = limitRange(historical.pl, est, timeFrame, rangeStart, rangeEnd)
        m[ChartSeries.BONUS] = limitRange(historical.bonus, est, timeFrame, rangeStart, rangeEnd)
        if (!spentKnown) {
            m.remove(ChartSeries.INVESTED)
            m.remove(ChartSeries.PL)
        }
    }
    return m
}

/**
 * The scoped wallet's ONE valued-balance line as (points, estimated
 * prefix). Same range semantics as the aggregate: the daily frames go
 * through [limitRange], the intraday frame already carries the narrowed
 * window in its rows. null = no line (intraday rows not loaded yet, an
 * empty narrowed window, or nothing valued for [scope]).
 */
fun walletFrameLine(
    scope: String,
    timeFrame: TimeFrame,
    walletData: Map<String, List<WalletDay>>,
    prices: Map<String, PriceSeries>,
    subWalletRows: List<String>?,
    intraday: Map<String, List<Pair<Long, Double>>>,
    daily: Map<String, List<Pair<Long, Double>>>,
    currentPrices: Map<String, Double>,
    nowTsSec: Long,
    window: LongRange?,
    today: LocalDate,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
): Pair<List<ChartPoint>, Int>? {
    val frame = timeFrame.intradayFrame
    if (frame != null) {
        val rows = subWalletRows ?: return null
        val win = window ?: return null
        return walletIntradayValueSeries(
            subWalletRows = rows,
            intraday = intraday,
            daily = daily,
            cur = scope,
            livePrices = currentPrices,
            nowTsSec = nowTsSec,
            frame = frame,
            windowStart = win.first,
            windowEnd = win.last,
        )?.let { it.value to it.estimatedCount }
    }
    return walletValueSeries(
        walletSeries = walletData,
        prices = prices,
        cur = scope,
        frame = timeFrame,
        today = today,
        currentPrices = currentPrices,
    )?.let { limitRange(it.value, it.estimatedCount, timeFrame, rangeStart, rangeEnd) }
}
