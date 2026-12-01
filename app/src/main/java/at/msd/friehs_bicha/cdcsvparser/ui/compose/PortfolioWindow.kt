package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import java.time.LocalDate

/**
 * The portfolio's return metrics over [from]..[to] (null = today): the
 * net-worth return series (same pricing as the Returns block) cut to the
 * window, through the core metric (TWR / MWR, and the window's PNL in EUR).
 * null = no series yet or nothing in the window; under 30 days the rates
 * come back marked while the PNL is still there.
 */
internal suspend fun portfolioWindowMetrics(
    from: LocalDate,
    to: LocalDate?,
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
    val first = from.toString()
    val last = to?.toString()
    // ISO dates compare as strings; the first kept line opens the window.
    val window = priced.lines.filter {
        val day = it.split(';')[1]
        day >= first && (last == null || day <= last)
    }
    if (window.isEmpty()) return null
    return ReturnsMetrics.fromLines(CoreService.returnMetrics(window))
}
