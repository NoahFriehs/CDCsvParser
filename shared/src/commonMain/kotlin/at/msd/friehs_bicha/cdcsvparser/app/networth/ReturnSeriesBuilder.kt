package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PriceSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parsePartSpent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlin.math.abs
import kotlin.math.max
import kotlinx.datetime.LocalDate

/**
 * The pricing step of the return metric: values the core's UNPRICED
 * per-wallet daily series into the priced `R;<YYYY-MM-DD>;<V>;<CF>` lines
 * that the core's `computeReturns` consumes. The math (TWR, the MWR/IRR
 * bisection, the guards) is core-side; this builder only prices, and it
 * prices with the chart's rule imported verbatim (last close at or before
 * the day + first-close back-fill before a symbol's first data point +
 * the live pin of the last day from the pass's prices) - so the last V
 * equals the net-worth screen's live tracked-assets figure by
 * construction: same asset basis (every inner wallet INCLUDING the EUR
 * cash buffer, which is fiat and valued at face - no history, no fetch -
 * and, like the tracked figure, a negative buffer counts as 0;
 * the bonus balance, which the tracked figure excludes, is excluded
 * here, too).
 *
 * CF_t is the day's net EXTERNAL EUR inflow: the cash wallets' balance
 * deltas plus the EUR really paid for coins and securities, so what a
 * purchase cost above the day's close (spread, fee) is a loss, as in the
 * value chart. Without the paid figures, and for a holding without a price
 * history, it is the balance delta minus the reward (bonus) delta at the
 * flow-day price. The running balance includes the rewards, so a reward
 * raises V without a flow - it is return, not money put in. A purchase paid
 * from the buffer nets to ~0 (the fiat leg plus the token leg), one paid
 * with money the export never deposited (the buffer clamped at 0) is an
 * inflow of the coins' value, a sale into the buffer nets to ~0. The
 * two never add up for one holding: they are the same purchase rows.
 *
 * Pure (no network, no core access): the price history arrives as passed
 * in (the deep-history chain cache), exactly like the chart values with.
 * One line per calendar day from the earliest known state to [today]
 * (quiet days carried forward: the price movement stays visible, and the
 * core's period math needs the unbroken day sequence).
 */
object ReturnSeriesBuilder {

    /** The built series: the core-ready lines + the window's first day
     * (the display's "since" label). [backedFrom] is the first day the
     * prices back: from it on, holdings valued with a back-filled
     * (estimated) price stay below [ESTIMATED_SHARE] of the value and no
     * held currency without any price carries that share of the cost; null
     * when no day is backed. A return metric starts there - the earlier
     * days ride flat estimates against exact fiat legs. */
    data class PricedSeries(
        val lines: List<String>,
        val firstDay: LocalDate?,
        val backedFrom: LocalDate? = firstDay,
        /** The last day whose value rides estimated prices for a share that matters; null = none. */
        val estimatedUntil: LocalDate? = null,
        /** The last day's value of the holdings with a live price and no history: on no earlier line. */
        val liveOnlyEur: Double = 0.0,
        /**
         * The same days without the cash wallets, from the first coin or
         * security on: what the return metrics take, as the value chart does.
         * null = nothing but cash.
         */
        val invested: PricedSeries? = null,
        /** The empty day before [firstDay]: a window that opens with the first purchase starts at the money paid for it. */
        val opening: String? = null,
        /** The sums over all [lines], per currency. */
        val totals: Totals = Totals(),
    ) {
        /** The lines from [backedFrom] on (empty when nothing is backed). */
        val backedLines: List<String>
            get() {
                val from = backedFrom?.toString() ?: return emptyList()
                return listOfNotNull(opening.takeIf { backedFrom == firstDay }) + lines.filter { it.split(';')[1] >= from }
            }
    }

    /** What the whole history sums up to, EUR per currency. */
    data class Totals(
        /** The money put in, where it is no payment ([paidEur]): the cash, and holdings without a price history. */
        val flows: Map<String, Double> = emptyMap(),
        /** The rewards at their day's price. */
        val rewards: Map<String, Double> = emptyMap(),
        /** Today's value. */
        val values: Map<String, Double> = emptyMap(),
        /** The payments of [paidCurrencies] together. */
        val paidEur: Double = 0.0,
    ) {
        val rewardSplit: NetWorthOrigin.Split get() = splitOf(rewards)
        val cryptoEur: Double get() = splitOf(values).cryptoEur
        val securitiesEur: Double get() = splitOf(values).securitiesEur

        /** The money put in per group; [paidSecuritiesEur] = the securities' share of [paidEur]. */
        fun putIn(paidSecuritiesEur: Double): NetWorthOrigin.Split = splitOf(flows).let {
            it.copy(cryptoEur = it.cryptoEur + paidEur - paidSecuritiesEur, securitiesEur = it.securitiesEur + paidSecuritiesEur)
        }

        private fun splitOf(eur: Map<String, Double>): NetWorthOrigin.Split {
            val (cash, held) = eur.entries.partition { FiatCash.isFiat(it.key) }
            val (securities, coins) = held.partition { Securities.isIsin(it.key) }
            return NetWorthOrigin.Split(coins.sumOf { it.value }, securities.sumOf { it.value }, cash.sumOf { it.value })
        }
    }

    /** The holdings whose payments [build] takes as paid: all with a price history. Cash is its own flow. */
    fun paidCurrencies(currencies: Collection<String>, history: Map<String, List<Pair<Long, Double>>>): List<String> =
        currencies.filter { !FiatCash.isFiat(it) && !history[it].isNullOrEmpty() }

    /**
     * What was paid into [currencies] per day: the core's money spent
     * ([spentRows], "YYYY-MM-DD;eur", net of sales) plus the coins moved
     * without a cost ([uncosted], see [TransferCost]). The value chart's
     * title counts the same.
     */
    fun paidPerDay(
        spentRows: List<String>,
        uncosted: List<String>,
        currencies: Collection<String>,
        history: Map<String, List<Pair<Long, Double>>>,
        todayPrices: Map<String, Double>,
    ): Map<LocalDate, Double> {
        val wanted = currencies.toSet()
        val legs = TransferCost.parse(uncosted).filter { it.currency in wanted }
        val flows = parsePartSpent(spentRows).map { it.date to it.value } + TransferCost.dailyFlows(legs, history, todayPrices)
        return flows.filter { it.second.isFinite() }.groupingBy { it.first }.fold(0.0) { sum, flow -> sum + flow.second }
    }

    /** What the securities among [currencies] paid out per day (the core's `PAYOUTS` rows, "YYYY-MM-DD;ISIN;eur"). */
    fun payoutsPerDay(rows: List<String>, currencies: Collection<String>): Map<LocalDate, Double> {
        val held = currencies.toSet()
        val out = HashMap<LocalDate, Double>()
        for (row in rows) {
            val f = row.split(';')
            val eur = f.getOrNull(2)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            val day = runCatching { LocalDate.parse(f[0]) }.getOrNull() ?: continue
            if (f[1] in held) out[day] = (out[day] ?: 0.0) + eur
        }
        return out
    }

    /** Below half a cent nothing is held (the core's rule). */
    private const val NOTHING = 0.005

    /** The share of the value that may ride estimated prices on a backed day. */
    const val ESTIMATED_SHARE = 0.01

    /**
     * @param walletSeries the core's per-wallet daily lines
     *        ("CURRENCY;YYYY-MM-DD;runningBalance;runningBonus", the
     *        buffer-inclusive scope: the EUR line is in here)
     * @param history the deep-history cache: currency -> ascending
     *        (utcEpochDay, daily EUR close)
     * @param livePrices the pass's prices for the last day (card parity
     *        pin; EUR is valued at face regardless)
     * @param today the device's current day (pins the last line)
     * @param costEur each currency's money spent (EUR): a held currency
     *        with no price at all is invisible in the value, so a day
     *        holding one that carries over [ESTIMATED_SHARE] of the cost
     *        is not backed either; priceless dust never blocks the window
     * @param paid the EUR paid into the holdings of [paidCurrencies] per day
     *        ([paidPerDay]); null = every movement counts at its day's close
     * @param paidIn the same payments without the day's sales
     * @param payouts what the held securities paid out per day (gross EUR):
     *        money the investments gave, for the lines without the cash
     */
    fun build(
        walletSeries: List<String>,
        history: Map<String, List<Pair<Long, Double>>>,
        livePrices: Map<String, Double>,
        today: LocalDate,
        costEur: Map<String, Double> = emptyMap(),
        paid: Map<LocalDate, Double>? = null,
        paidIn: Map<LocalDate, Double> = emptyMap(),
        payouts: Map<LocalDate, Double> = emptyMap(),
    ): PricedSeries {
        val walletDays = parseWalletSeries(walletSeries)
        val dates = walletDays.values.flatten().map { it.date }
        if (dates.isEmpty()) return PricedSeries(emptyList(), null)
        val firstDate = dates.min()
        // The domain always spans first activity .. today (the last day
        // pins the live prices, card parity - the chart's rule); a fully
        // future-dated export ends at its last data day instead.
        val pinDay = if (today >= firstDate) today else dates.max()
        val priceSeries = history.mapValues { PriceSeries(it.value) }

        /** The chart's rule: last close at or before [day] (with the
         * first-close back-fill inside [PriceSeries.priceAt]); the last
         * day additionally pins the live pass price. The EUR buffer is
         * fiat: face value, no source of its own. */
        fun priceAt(cur: String, day: LocalDate): Double? = when {
            cur == "EUR" -> 1.0
            day == pinDay -> livePrices[cur] ?: priceSeries[cur]?.priceAt(day.toEpochDays())
            else -> priceSeries[cur]?.priceAt(day.toEpochDays())
        }

        /** True when [cur] is valued on [day] with the first-close back-fill. */
        fun estimated(cur: String, day: LocalDate): Boolean {
            if (cur == "EUR" || (day == pinDay && livePrices[cur] != null)) return false
            val first = priceSeries[cur]?.points?.firstOrNull()?.first ?: return false
            return day.toEpochDays() < first
        }

        val totalCost = costEur.values.sumOf { max(0.0, it) }
        fun materialByCost(cur: String) =
            totalCost > 0.0 && max(0.0, costEur[cur] ?: 0.0) >= totalCost * ESTIMATED_SHARE
        val materialUnpriced = walletDays.keys.filter { cur ->
            cur != "EUR" && priceSeries[cur] == null && livePrices[cur] == null && materialByCost(cur)
        }.toSet()
        // A holding with a live price but no history yet (still loading) is
        // priced on the last day only: before it, it would count as 0 and
        // its whole value as a gain. By cost, or by its share of today's value.
        val finalValue = walletDays.mapValues { (cur, days) ->
            abs(days.last().balance * (priceAt(cur, pinDay) ?: 0.0))
        }
        val totalValue = finalValue.values.sum()
        fun liveOnlyOf(total: Double) = walletDays.keys.filter { cur ->
            cur != "EUR" && priceSeries[cur] == null && livePrices[cur] != null &&
                (materialByCost(cur) || total > 0.0 && (finalValue[cur] ?: 0.0) >= total * ESTIMATED_SHARE)
        }.toSet()
        val liveOnly = liveOnlyOf(totalValue)
        // Of what is invested its share is larger: cash must not hide it.
        val liveOnlyInvested = liveOnlyOf(finalValue.filterKeys { !FiatCash.isFiat(it) }.values.sum())

        val capacity = (pinDay.toEpochDays() - firstDate.toEpochDays() + 1).toInt()
        val unpricedBeforeToday = materialUnpriced + liveOnly
        val lines = ArrayList<String>(capacity)
        val cash = walletDays.keys.filter { FiatCash.isFiat(it) }.toSet()
        val investedFrom = walletDays.filterKeys { it !in cash }.values.flatten().minOfOrNull { it.date }
        val investedLines = ArrayList<String>(capacity)
        // Per currency: the running balance at the END of the last
        // processed day (the series carries running values, not deltas) +
        // the cursor into its ascending day list.
        val lastBalance = HashMap<String, Double>()
        val lastBonus = HashMap<String, Double>()
        val asPaid = if (paid == null) emptySet() else paidCurrencies(walletDays.keys, history).toSet()
        val cursor = HashMap<String, Int>()
        val flowSums = HashMap<String, Double>()
        val rewardSums = HashMap<String, Double>()
        var paidSum = 0.0
        var lastEstimatedDay: LocalDate? = null
        var estimatedUntil: LocalDate? = null
        var lastEstimatedInvested: LocalDate? = null
        var investedEstimatedUntil: LocalDate? = null
        var day = firstDate
        while (day <= pinDay) {
            var cf = paid?.get(day) ?: 0.0
            paidSum += cf
            var cashFlow = 0.0
            for ((cur, days) in walletDays) {
                var i = cursor[cur] ?: 0
                while (i < days.size && days[i].date <= day) {
                    // The point was emitted ON its date (the calendar
                    // cursor walks day by day): the flow is delta x the
                    // flow-day price. A currency without ANY price source
                    // contributes nothing - to the value AND to the flow
                    // (the measured basis excludes it, the chart's
                    // "contributes 0" rule).
                    // A negative buffer is EUR spent but never deposited in
                    // this export: 0, like the tracked figure (a negative
                    // value would void both metrics).
                    val balance = if (cur == "EUR") max(0.0, days[i].balance) else days[i].balance
                    val bonus = days[i].bonus
                    val reward = bonus - (lastBonus[cur] ?: 0.0)
                    val inflow = (balance - (lastBalance[cur] ?: 0.0)) - reward
                    if (reward != 0.0) priceAt(cur, days[i].date)?.let { rewardSums[cur] = (rewardSums[cur] ?: 0.0) + reward * it }
                    if (cur !in asPaid) {
                        priceAt(cur, days[i].date)?.let { p ->
                            if (inflow != 0.0) {
                                cf += inflow * p
                                flowSums[cur] = (flowSums[cur] ?: 0.0) + inflow * p
                                if (cur in cash) cashFlow += inflow * p
                            }
                        }
                    }
                    lastBalance[cur] = balance
                    lastBonus[cur] = bonus
                    i++
                }
                cursor[cur] = i
            }
            var value = 0.0
            var cashValue = 0.0
            var estimatedValue = 0.0
            for ((cur, balance) in lastBalance) {
                val p = priceAt(cur, day) ?: continue
                value += balance * p
                if (cur in cash) cashValue += balance * p
                if (estimated(cur, day)) estimatedValue += abs(balance * p)
            }
            val unpriced = (if (day != pinDay) unpricedBeforeToday else materialUnpriced)
                .filter { abs(lastBalance[it] ?: 0.0) > 1e-9 }
            val unpricedHeld = unpriced.isNotEmpty()
            if (investedFrom != null && day >= investedFrom) {
                val invested = value - cashValue
                val estimatedInvested = estimatedValue > 0.0 && (invested <= 0.0 || estimatedValue >= invested * ESTIMATED_SHARE)
                if (estimatedInvested) investedEstimatedUntil = day
                val notPriced = (if (day != pinDay) unpriced + liveOnlyInvested else unpriced)
                    .any { it !in cash && abs(lastBalance[it] ?: 0.0) > 1e-9 }
                if (estimatedInvested || notPriced) lastEstimatedInvested = day
                // Nothing held any more is told from a price that is missing.
                val empty = if (!notPriced && abs(invested) < NOTHING) ";C" + format(max(0.0, paidIn[day] ?: 0.0)) else ""
                investedLines.add("R;" + day + ";" + format(invested) + ";" + format(cf - cashFlow - (payouts[day] ?: 0.0)) + empty)
            }
            val estimatedDay = estimatedValue > 0.0 && (value <= 0.0 || estimatedValue >= value * ESTIMATED_SHARE)
            if (estimatedDay) estimatedUntil = day
            if (unpricedHeld || estimatedDay) lastEstimatedDay = day
            lines.add("R;" + day + ";" + format(value) + ";" + format(cf))
            day = day.plusDays(1)
        }
        fun backedAfter(lastEstimated: LocalDate?, first: LocalDate) = when (lastEstimated) {
            null -> first
            pinDay -> null
            else -> lastEstimated.plusDays(1)
        }
        val liveOnlyEur = walletDays.keys
            .filter { it != "EUR" && priceSeries[it] == null && livePrices[it] != null }
            .sumOf { (lastBalance[it] ?: 0.0) * (livePrices[it] ?: 0.0) }
        val values = lastBalance.mapValues { (cur, balance) -> balance * (priceAt(cur, pinDay) ?: 0.0) }
        val totals = Totals(flowSums, rewardSums, values, paidSum)
        val invested = investedFrom?.let {
            PricedSeries(
                investedLines, it, backedAfter(lastEstimatedInvested, it), investedEstimatedUntil, liveOnlyEur,
                opening = "R;" + it.plusDays(-1) + ";" + format(0.0) + ";" + format(0.0) + ";C" + format(0.0),
            )
        }
        return PricedSeries(lines, firstDate, backedAfter(lastEstimatedDay, firstDate), estimatedUntil, liveOnlyEur, invested, totals = totals)
    }

    /**
     * The same priced `R;<day>;<V>;<CF>` lines for ONE wallet ([currency]):
     * V = its balance x the day's price; CF = the balance change that is
     * not a reward, at the flow-day price - a buy or a transfer in is
     * money put in, a sale or a transfer out money taken out, while a
     * reward grows the value without a flow (it IS the wallet's return).
     * Not the EUR paid: a swap hands on the coins' average cost, which in one
     * wallet would read as a gain or loss of the swap's day.
     * Same price rule as [build] (last close at or before the day, the live
     * pin on [today]). Empty for the EUR buffer (fiat has no return), a
     * currency without lines or prices, or fewer than two priced days;
     * [PricedSeries.firstDay] = the first day with a REAL price: the return
     * of days before the first known close would be that of a made-up one.
     */
    fun buildWallet(
        walletSeries: List<String>,
        currency: String,
        history: Map<String, List<Pair<Long, Double>>>,
        livePrice: Double?,
        today: LocalDate,
    ): PricedSeries {
        if (currency == "EUR") return PricedSeries(emptyList(), null)
        val days = parseWalletSeries(walletSeries)[currency].orEmpty()
        val prices = history[currency]?.let { PriceSeries(it) }
        if (days.isEmpty() || (prices == null && livePrice == null)) return PricedSeries(emptyList(), null)
        val firstDate = days.first().date
        val pinDay = if (today >= firstDate) today else days.last().date
        fun priceAt(day: LocalDate): Double? =
            if (day == pinDay) livePrice ?: prices?.priceAt(day.toEpochDays()) else prices?.priceAt(day.toEpochDays())

        val firstClose = prices?.points?.firstOrNull()?.first ?: Long.MAX_VALUE
        val lines = ArrayList<String>()
        var balance = 0.0
        var bonus = 0.0
        var i = 0
        var day = firstDate
        while (day <= pinDay) {
            var cf = 0.0
            while (i < days.size && days[i].date <= day) {
                val point = days[i]
                val inflow = (point.balance - balance) - (point.bonus - bonus)
                priceAt(point.date)?.let { p -> if (inflow != 0.0) cf += inflow * p }
                balance = point.balance
                bonus = point.bonus
                i++
            }
            val p = priceAt(day)
            // The window opens with the position as it is: what was bought before is no flow of its first day.
            val opening = lines.isEmpty() && day > firstDate
            if (p != null && (day == pinDay || day.toEpochDays() >= firstClose)) {
                lines.add("R;" + day + ";" + format(balance * p) + ";" + format(if (opening) 0.0 else cf))
            }
            day = day.plusDays(1)
        }
        // One priced day (a live price without history) is no window: the
        // label would name the first holding day next to a 0-day span.
        if (lines.size < 2) return PricedSeries(emptyList(), null)
        return PricedSeries(lines, LocalDate.parse(lines.first().split(';')[1]))
    }

    /**
     * [lines] with a benchmark's close appended (`R;<day>;<V>;<CF>;<B>`),
     * the core's public-market-equivalent input: the last close at or
     * before the day from [daily] (epoch day, EUR close, ascending), "-"
     * before the benchmark's first close. Never back-filled - a made-up
     * starting price would invent the comparison.
     */
    fun withBenchmark(lines: List<String>, daily: List<Pair<Long, Double>>): List<String> {
        var i = 0
        var close: Double? = null
        return lines.map { line ->
            val day = LocalDate.parse(line.split(';')[1]).toEpochDays()
            while (i < daily.size && daily[i].first <= day) {
                if (daily[i].second > 0.0) close = daily[i].second
                i++
            }
            val price = close?.let { format(it) } ?: "-"
            // The mark of a day that ends with nothing held stays last.
            val mark = line.lastIndexOf(";C")
            if (mark < 0) "$line;$price" else line.substring(0, mark) + ";" + price + line.substring(mark)
        }
    }

    /** Six decimals - the house's std::to_string convention; the core's
     * strict double parser reads it back verbatim. */
    private fun format(v: Double): String = Fmt.fixed(v, 6)
}
