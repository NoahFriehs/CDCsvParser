package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PriceSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlin.math.abs
import kotlinx.datetime.LocalDate

/**
 * The delta basis of the Main summary chip: the previous point the
 * headline is compared against. No Android imports on purpose (JVM-tested).
 */
enum class DeltaBasis(val days: Long) {
    /** The 24 h basis (the default). */
    DAY(1),

    /** The "30 days ago" basis (the optional setting). */
    THIRTY_DAYS(30),
}

/**
 * The resolved state of the Main summary hero block: the headline figure
 * and the point-in-time delta chip.
 *
 * Pure (JVM-tested) result of [SummaryDelta.Companion.deltaChipSnapshot].
 * The chip is self-describing: the active [basis] is part of its label, so
 * the rendered number always says what it measures.
 *
 * @property headlineEur the headline figure in EUR: the core's NET WORTH
 *   when the sheet carries any entry, and the (degraded) tracked-assets
 *   figure when it does not (the caller then shows the add-liabilities
 *   hint row).
 * @property isNetWorth true = the sheet is non-empty (the headline is a
 *   net worth); false = the degraded tracked-assets state.
 * @property deltaEur the headline's tracked part vs the [basis] point in
 *   EUR (signed); null = no honest delta can be shown (the chip renders
 *   "–", never a fabricated 0.0 %).
 * @property deltaPercent the change in percent of the previous HEADLINE
 *   (signed): the previous net worth under a net-worth headline (null when
 *   today's or the previous net worth is not positive), else |previous
 *   tracked value| (null when it is exactly 0.0); null whenever [deltaEur]
 *   is null.
 * @property basis the active comparison basis.
 */
data class SummaryDelta(
    val headlineEur: Double,
    val isNetWorth: Boolean,
    val deltaEur: Double?,
    val deltaPercent: Double?,
    val basis: DeltaBasis,
) {
    companion object {
        /** The share of today's value that may sit in symbols without a basis-day price. */
        const val UNCOMPARED_SHARE = 0.01

        /**
         * The point-in-time delta builder of the Main summary hero. Inputs
         * are EXACTLY the same data the charts plot:
         * the core's unpriced per-wallet daily series (buffer-inclusive
         * scope, the EUR line in there) valued with the price valid at
         * each day - the chart's rule imported verbatim: the last close
         * at or before the day (first-close back-fill), the last day
         * additionally pinned at the live pass price (card parity), the
         * EUR buffer at face value.
         *
         * HONESTY RULE: both points value the SAME symbols - those with a
         * price on both days (the EUR buffer always). A symbol without any
         * price on either day stays out of both, like it stays out of the
         * headline (real exports hold dozens of unlisted airdrop tokens).
         * The chip shows "–" (null) when the basis predates the series'
         * first day, when nothing is priced on both days, or when symbols
         * priced today but not on the basis day make up
         * [UNCOMPARED_SHARE] or more of today's value - leaving them out
         * would then move the number.
         *
         * The delta is measured on the parts of the net worth that move
         * with the market: the point-in-time EUR value of every wallet
         * incl. the buffer, plus the stock holdings. The headline itself (net
         * worth vs the degraded tracked figure) comes from the core's
         * snapshot line; the math is never re-computed here.
         *
         * @param walletSeries the core's per-wallet daily lines
         *   ("CURRENCY;YYYY-MM-DD;runningBalance;runningBonus")
         * @param history the deep-history cache: currency -> ascending
         *   (utcEpochDay, daily EUR close)
         * @param livePrices the pass's prices for the last day (card
         *   parity pin; EUR is valued at face regardless)
         * @param today the device's current day (pins the last point)
         * @param basis the active comparison basis
         * @param sheetLines the core's snapshot lines (the first line is
         *   the NW line; empty/malformed = no live state, null)
         *
         * @return the resolved hero state, or null when the snapshot line
         *   is absent/malformed (the caller hides the card).
         */
        fun deltaChipSnapshot(
            walletSeries: List<String>,
            history: Map<String, List<Pair<Long, Double>>>,
            livePrices: Map<String, Double>,
            today: LocalDate,
            basis: DeltaBasis,
            sheetLines: List<String>,
        ): SummaryDelta? {
            val snap = sheetLines.firstOrNull()?.let { NetWorthSnapshot.parse(it) }
                ?: return null
            val walletDays = parseWalletSeries(walletSeries)
            val series = history.mapValues { PriceSeries(it.value) }
            val dates = walletDays.values.flatten().map { it.date }
            val firstDate = dates.minOrNull() ?: return base(snap, basis, null, null, null)

            // The domain always spans first activity .. today (the last
            // day pins the live prices, card parity - the chart's rule);
            // a fully future-dated export ends at its last data day.
            val pinDay = if (today >= firstDate) today else dates.max()
            val prevDay = pinDay.minusDays(basis.days)

            var deltaEur: Double? = null
            var deltaPercent: Double? = null
            if (prevDay >= firstDate) {
                val prevBalances = balancesAtEnd(walletDays, prevDay)
                val lastBalances = balancesAtEnd(walletDays, pinDay)
                val held = (prevBalances.filterValues { it != 0.0 }.keys + lastBalances.filterValues { it != 0.0 }.keys)
                val compared = held.filter { cur ->
                    priceAt(cur, prevDay, false, series, livePrices) != null &&
                        priceAt(cur, pinDay, true, series, livePrices) != null
                }.toSet()
                val uncomparedToday = (held - compared).sumOf { cur ->
                    val p = priceAt(cur, pinDay, true, series, livePrices) ?: return@sumOf 0.0
                    abs((lastBalances[cur] ?: 0.0) * p)
                }
                val valueLast = valueAt(lastBalances.filterKeys { it in compared }, pinDay, true, series, livePrices)
                if (compared.isNotEmpty() && (uncomparedToday == 0.0 || uncomparedToday < (valueLast + uncomparedToday) * UNCOMPARED_SHARE)) {
                    val valuePrev = valueAt(prevBalances.filterKeys { it in compared }, prevDay, false, series, livePrices)
                    deltaEur = valueLast - valuePrev
                    // A percent over an exactly zero previous value is
                    // undefined (not 0.0): the amount still stands, the
                    // percent renders "–".
                    deltaPercent = if (valuePrev != 0.0) {
                        deltaEur / abs(valuePrev) * 100.0
                    } else {
                        null
                    }
                }
            }
            return base(snap, basis, deltaEur, deltaPercent, NetWorthSnapshot.sheetValueAt(sheetLines, prevDay))
        }

        /**
         * The tracked value of each of the last [days] days up to the pin
         * day (oldest first; fewer when the series starts later): the
         * widget's sparkline. Same inputs and price rule as
         * [deltaChipSnapshot]. Only symbols with a daily history and a
         * pin-day price count, on EVERY day - a symbol priced today but
         * not before would otherwise add a cliff on the last point.
         * Empty = no wallet series.
         */
        fun dailyValues(
            walletSeries: List<String>,
            history: Map<String, List<Pair<Long, Double>>>,
            livePrices: Map<String, Double>,
            today: LocalDate,
            days: Int,
        ): List<Double> {
            val walletDays = parseWalletSeries(walletSeries)
            val series = history.mapValues { PriceSeries(it.value) }
            val dates = walletDays.values.flatten().map { it.date }
            val firstDate = dates.minOrNull() ?: return emptyList()
            val pinDay = if (today >= firstDate) today else dates.max()
            val start = maxOf(firstDate, pinDay.minusDays(days - 1L))
            val priced = walletDays.keys.filter { cur ->
                cur == "EUR" || (series[cur] != null && priceAt(cur, pinDay, true, series, livePrices) != null)
            }.toSet()
            val out = ArrayList<Double>()
            var day = start
            while (day <= pinDay) {
                val balances = balancesAtEnd(walletDays, day).filterKeys { it in priced }
                out.add(valueAt(balances, day, day == pinDay, series, livePrices))
                day = day.plusDays(1)
            }
            return out
        }

        /**
         * The headline decision (pure): an EMPTY sheet (no liabilities, no
         * non-financial assets) cannot claim a net worth - it degrades to
         * the tracked-assets figure (the hint row is the caller's);
         * otherwise the core's net stands as the headline.
         * [sheetAtBasis] = the sheet's recorded value on the basis day.
         */
        private fun base(
            snap: NetWorthSnapshot,
            basis: DeltaBasis,
            deltaEur: Double?,
            deltaPercent: Double?,
            sheetAtBasis: Double?,
        ): SummaryDelta {
            val sheetEmpty = snap.nonFinancialEur == 0.0 && snap.liabilitiesEur == 0.0
            val headline = if (sheetEmpty) snap.trackedAssetsEur else snap.netWorthEur
            val sheetChange = sheetAtBasis?.let { snap.nonFinancialEur - snap.liabilitiesEur - it } ?: 0.0
            return SummaryDelta(
                headlineEur = headline,
                isNetWorth = !sheetEmpty,
                deltaEur = deltaEur,
                deltaPercent = when {
                    !sheetEmpty -> netWorthPercent(headline, deltaEur, sheetChange)
                    // Bank money is in the headline, not in the wallets the change was read from.
                    deltaEur != null && deltaPercent != null -> netWorthPercent(headline, deltaEur, 0.0) ?: deltaPercent
                    else -> deltaPercent
                },
                basis = basis,
            )
        }

        /**
         * The chip percent under a net-worth headline: the wallet change
         * over the previous NET WORTH = headline - delta - [sheetChangeEur]
         * (the sheet's change since the basis day, from the core's daily
         * record; 0 without a record). A debt entered today moves the
         * headline but not the delta, so without it the percent would
         * divide by a "previous" that never existed. A percent of a zero or
         * negative net worth reads backwards, so it is left out (null) when
         * either side is not positive.
         */
        internal fun netWorthPercent(headlineEur: Double, deltaEur: Double?, sheetChangeEur: Double = 0.0): Double? {
            if (deltaEur == null || headlineEur <= 0.0) return null
            val previous = headlineEur - deltaEur - sheetChangeEur
            return if (previous > 0.0) deltaEur / previous * 100.0 else null
        }

        /**
         * The running balance per currency at the END of [day]: the last
         * emitted point at or before [day] (the series carries running
         * values, quiet days carry the last one forward); a currency
         * without such a point holds 0.0 (the core emits no zero state).
         */
        private fun balancesAtEnd(
            walletDays: Map<String, List<WalletDay>>,
            day: LocalDate,
        ): Map<String, Double> {
            val out = HashMap<String, Double>()
            for ((cur, days) in walletDays) {
                var balance = 0.0
                for (point in days) {
                    if (point.date > day) break
                    balance = point.balance
                }
                out[cur] = balance
            }
            return out
        }

        /**
         * The chart's price rule for ONE symbol at [day]: face value for
         * the EUR buffer; the last day additionally pinned at the live
         * pass price (fallback: the history close - the chart's pin-day
         * rule); any other day: the last history close at or before it
         * (first-close back-fill inside [PriceSeries.priceAt]).
         */
        private fun priceAt(
            cur: String,
            day: LocalDate,
            isPinDay: Boolean,
            series: Map<String, PriceSeries>,
            livePrices: Map<String, Double>,
        ): Double? {
            if (cur == "EUR") return 1.0
            if (isPinDay) livePrices[cur]?.let { return it }
            return series[cur]?.priceAt(day.toEpochDays())
        }


        /**
         * The point's EUR value: sum over the held balances at [day] with
         * the day's price (a symbol without a price contributes 0 - the
         * chart's "contributes 0" rule; the caller passes only the symbols
         * priced on both days). A negative
         * EUR buffer counts as 0, like the core's tracked figure: it is
         * money from outside the export, not a debt.
         */
        private fun valueAt(
            balances: Map<String, Double>,
            day: LocalDate,
            isPinDay: Boolean,
            series: Map<String, PriceSeries>,
            livePrices: Map<String, Double>,
        ): Double {
            var value = 0.0
            for ((cur, balance) in balances) {
                if (balance == 0.0 || (cur == "EUR" && balance < 0.0)) continue
                priceAt(cur, day, isPinDay, series, livePrices)?.let { value += balance * it }
            }
            return value
        }
    }
}
