package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.wallet.held
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.datetime.LocalDate

/**
 * The posted [series] as priced return lines: value and payments per day, the
 * payments as the EUR really paid. null without a holding. [spentOf] asks the
 * core for the money spent on a set of currencies.
 */
internal suspend fun pricedPortfolio(
    series: ChartSeries,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    payouts: List<String>,
    paidInOf: suspend (List<String>) -> List<String>,
    spentOf: suspend (List<String>) -> List<String>,
): ReturnSeriesBuilder.PricedSeries? {
    val currencies = parseWalletSeries(series.wallet).keys.toList()
    if (currencies.isEmpty()) return null
    val closes = history.mapValues { it.value.points }
    // The same source the core's price push uses, so the last value equals the tracked-assets figure.
    val live = HeldPrices.fromCache(currencies)
    val payable = ReturnSeriesBuilder.paidCurrencies(currencies, closes)
    val spent = if (payable.isEmpty()) emptyList() else spentOf(payable)
    val paidIn = if (payable.isEmpty()) emptyList() else paidInOf(payable)
    return ReturnSeriesBuilder.build(
        walletSeries = series.wallet,
        history = closes,
        livePrices = live,
        today = LocalDate.now(),
        costEur = walletCosts(Core.heldWallets),
        paid = ReturnSeriesBuilder.paidPerDay(spent, series.uncosted, payable, closes, live),
        paidIn = ReturnSeriesBuilder.paidPerDay(paidIn, emptyList(), payable, closes, live),
        payouts = ReturnSeriesBuilder.payoutsPerDay(payouts, payable),
    )
}

/**
 * The portfolio's return metrics over [from]..[to] (null = today): the
 * return series without the cash (as in the Returns block) cut to the
 * window, through the core metric (TWR / MWR, and the window's PNL in EUR).
 * null = no series yet or nothing in the window; under 30 days the rates
 * come back marked while the PNL is still there. [requireFull]: null too
 * when prices start inside the window (a month's figure must cover the month).
 */
internal suspend fun portfolioWindowMetrics(
    from: LocalDate,
    to: LocalDate?,
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    requireFull: Boolean = false,
): ReturnsMetrics? {
    val series = Core.chartSeriesFeed.value ?: return null
    val priced = pricedPortfolio(series, history, CoreSheet.payouts(), CoreSheet::paidInOf, CoreSheet::spentOf)?.invested ?: return null
    // Never before the backed window: earlier days ride estimated prices.
    val backed = priced.backedFrom ?: return null
    val first = windowStart(from, backed, requireFull, priced.firstDay)?.toString() ?: return null
    val last = to?.toString()
    // ISO dates compare as strings; the first kept line opens the window.
    // A window from before the first purchase opens with nothing held.
    val opening = priced.opening?.takeIf { backed == priced.firstDay && from < backed }
    val window = listOfNotNull(opening) + priced.lines.filter {
        val day = it.split(';')[1]
        day >= first && (last == null || day <= last)
    }
    if (window.size == (if (opening == null) 0 else 1)) return null
    return ReturnsMetrics.fromLines(CoreService.returnMetrics(window))
}

/**
 * The window's first priced day: [from], or [backed] when prices start later;
 * null when they start later and the figure must cover the whole window.
 */
internal fun windowStart(from: LocalDate, backed: LocalDate, requireFull: Boolean, firstDay: LocalDate? = null): LocalDate? = when {
    backed <= from -> from
    // Nothing was held before: the month of the first purchase is covered from it on.
    backed == firstDay -> backed
    requireFull -> null
    else -> backed
}

/**
 * Joins the shared price pass for every held currency whose history does not
 * reach back to [from]: the pass otherwise covers only what the Overview asked.
 */
internal fun joinPassFrom(from: LocalDate, history: Map<String, PriceHistoryProvider.DailyPrices>) {
    val series = Core.chartSeriesFeed.value ?: return
    val today = LocalDate.now().toEpochDays()
    val oldest = from.toEpochDays()
    priceHistoryCodes(parseWalletSeries(series.wallet).keys).forEach { currency ->
        val first = history[currency]?.points?.firstOrNull()?.first
        if (first == null || first > oldest) PriceHistoryPass.ensureAlso(currency, (today - oldest + 1).toInt())
    }
}

/** The codes a coin / stock price history exists for. */
internal fun priceHistoryCodes(currencies: Collection<String>): List<String> =
    currencies.filterNot { FiatCash.isFiat(it) }

/** Money spent per currency (EUR), summed over its wallets: the cost share of an unpriced holding. */
internal fun walletCosts(wallets: List<Wallet>): Map<String, Double> =
    wallets.held().groupBy { it.currencyType }.mapValues { (_, ws) -> ws.sumOf { it.moneySpent.toDouble() } }
