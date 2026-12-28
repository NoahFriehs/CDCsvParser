package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart


// ------------------------------------------------------------------------
// The all-series overlay.

/** One single-series point list as overlay input: [points] on its own
 *  bucket keys, [estimated] = the leading (dashed) prefix, [series] the
 *  series it came from. [flow] = each bucket's own payments: a bucket
 *  without one is 0, nothing carries over. */
data class OverlaySeries(val series: ChartSeries, val points: List<ChartPoint>, val estimated: Int, val flow: Boolean = false)

/** One overlay series projected onto the COMMON grid (see [alignOverlay]):
 *  [values] per grid slot plus the leading estimated prefix on that grid. */
data class AlignedSeries(val series: ChartSeries, val values: List<Double>, val estimated: Int)

/**
 * Projects the single-series point lists of one frame onto their UNION of
 * bucket keys (the overlay grid; the ISO keys sort chronologically in
 * every frame). The single-series charts each use their own point
 * indices, which only coincide when every series has points in every
 * bucket - an export with long quiet months in one series and not in
 * another would otherwise DRIFT the overlay. A missing slot takes the
 * carried-forward value (0 before the series' first point), in a
 * [OverlaySeries.flow] always 0. Estimated = the leading common slots before
 * the series' own first real key (its [OverlaySeries.estimated]-th point).
 *
 * @return (grid keys oldest first, the aligned series in input order).
 */
fun alignOverlay(series: List<OverlaySeries>): Pair<List<String>, List<AlignedSeries>> {
    if (series.isEmpty()) return emptyList<String>() to emptyList()
    val keys = LinkedHashSet<String>()
    for (s in series) for (p in s.points) keys.add(p.key)
    if (keys.isEmpty()) return emptyList<String>() to series.map { AlignedSeries(it.series, emptyList(), 0) }
    val grid = keys.sorted()
    val aligned: List<AlignedSeries> = series.map { s ->
        if (s.points.isEmpty()) {
            AlignedSeries(s.series, List(grid.size) { 0.0 }, 0)
        } else {
            val values = ArrayList<Double>(grid.size)
            // A slot is estimated only when the value it shows came from an
            // ESTIMATED own point (carried or direct) - the leading slots
            // before the series' first point are plain zeros, not estimates.
            var carry = 0.0
            var carryEstimated = false
            var i = 0
            val slotEstimated = ArrayList<Boolean>(grid.size)
            for (k in grid) {
                while (i < s.points.size && s.points[i].key < k) {
                    carry = s.points[i].value
                    carryEstimated = i < s.estimated
                    i++
                }
                val own = i < s.points.size && s.points[i].key == k
                values.add(if (own) s.points[i].value else if (s.flow) 0.0 else carry)
                slotEstimated.add(if (own) i < s.estimated else carryEstimated)
            }
            // Through the LAST estimated slot: zeros before it draw no real line either.
            AlignedSeries(s.series, values, slotEstimated.indexOfLast { it } + 1)
        }
    }
    return grid to aligned
}

/**
 * The STOCK series (value/pl/bonus) of one intraday frame from
 * the raw core rows: the per-currency symbols of the wallet rows are priced
 * with [flattenIntraday] (refinement first, then daily-close-held-flat,
 * then the live pin), then [historicalWindowState] values the running
 * positions per window. The spent (flow) series needs none of the pricing
 * and comes straight from [parseSubDailySpent].
 *
 * @param intraday refined sub-daily points per symbol (may be empty).
 * @param daily daily closes per symbol (the flatten fallback source).
 * @param livePrices the live prices (the same map the cards use).
 * @param windowStart the visible window start (default: the frame's grid
 *        start, [intradayGridStart]).
 * @param windowEnd the EXCLUSIVE visible window end (default: now - the
 *        full frame span); a narrowed past window ends the line there.
 */
fun intradaySeries(
    subSpentRows: List<String>,
    subWalletRows: List<String>,
    intraday: Map<String, List<Pair<Long, Double>>>,
    daily: Map<String, List<Pair<Long, Double>>>,
    livePrices: Map<String, Double>,
    nowTsSec: Long,
    frame: IntradayFrame,
    windowStart: Long = intradayGridStart(nowTsSec, frame),
    windowEnd: Long = nowTsSec,
): HistoricalSeries {
    val wallet = parseWalletWindows(subWalletRows)
    val pricing = HashMap<String, IntradayPricing>()
    for (cur in wallet.keys) {
        flattenIntraday(
            intraday[cur].orEmpty(),
            daily[cur].orEmpty(),
            livePrices[cur],
            nowTsSec,
            frame,
            windowStart,
            windowEnd,
        )?.let { pricing[cur] = it }
    }
    return historicalWindowState(parseSubDailySpent(subSpentRows), wallet, pricing)
}

/**
 * The intraday counterpart of [walletValueSeries]: one wallet's valued-
 * balance trajectory on the frame's window grid, derived from the SAME raw
 * rows and the SAME pipeline as [intradaySeries] with every non-[cur] row
 * and symbol filtered out up front - so the window alignment, the opening-
 * line carry, the daily-close fallback and the live pin are the identical
 * code path as the aggregate. No spent flow (same rationale as
 * [walletValueSeries]: only [HistoricalSeries.value] carries meaning).
 *
 * @return the single-wallet series, or null when the wallet has no
 *         sub-daily rows at all (panel empty state, not a zero line).
 */
fun walletIntradayValueSeries(
    subWalletRows: List<String>,
    intraday: Map<String, List<Pair<Long, Double>>>,
    daily: Map<String, List<Pair<Long, Double>>>,
    cur: String,
    livePrices: Map<String, Double>,
    nowTsSec: Long,
    frame: IntradayFrame,
    windowStart: Long = intradayGridStart(nowTsSec, frame),
    windowEnd: Long = nowTsSec,
): HistoricalSeries? {
    val ownRows = subWalletRows.filter { it.startsWith("$cur;") }
    if (ownRows.isEmpty()) return null
    return intradaySeries(
        subSpentRows = emptyList(),
        subWalletRows = ownRows,
        intraday = intraday.filterKeys { it == cur },
        daily = daily.filterKeys { it == cur },
        livePrices = livePrices,
        nowTsSec = nowTsSec,
        frame = frame,
        windowStart = windowStart,
        windowEnd = windowEnd,
    )
}
