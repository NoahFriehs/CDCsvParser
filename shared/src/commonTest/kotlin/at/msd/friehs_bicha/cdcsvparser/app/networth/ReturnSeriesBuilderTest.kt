package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The returns builder is the metric's ONLY app-side logic - its output
 * lines are the core's input, so they are pinned byte-for-byte against
 * small synthetic caches (the metric math itself is core-suite-pinned;
 * the JVM does not re-assert it).
 */
class ReturnSeriesBuilderTest {

    private val d0 = LocalDate(2023, 1, 1)
    private val d1 = LocalDate(2023, 1, 2)
    private val d2 = LocalDate(2023, 1, 3)

    @Test
    fun pinsPricedLinesAgainstCachedHistory() {
        // The chart's rule, byte-pinned: last close at or before the day
        // (first-close back-fill), EUR valued at face, quiet days carried
        // forward.
        val history = mapOf(
            "BTC" to listOf(d0.toEpochDays() to 100.0, d2.toEpochDays() to 130.0),
        )
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "BTC;$d0;1.0;0.0",
                "BTC;$d2;1.5;0.0",
                "EUR;$d0;200.0;0.0",
                "EUR;$d2;350.0;0.0",
            ),
            history = history,
            livePrices = emptyMap(),
            today = d2,
        )
        assertEquals(d0, priced.firstDay)
        assertEquals(
            listOf(
                "R;$d0;300.000000;300.000000",   // 1 BTC x 100 + 200 buffer; CF = 100 + 200
                "R;$d1;300.000000;0.000000",     // quiet day
                "R;$d2;545.000000;215.000000",   // 1.5 BTC x 130 + 350; CF = 0.5 x 130 + 150
            ),
            priced.lines,
        )
    }

    @Test
    fun pinsLiveValueAndDropsSymbolsWithoutAnyPriceSource() {
        // The last day pins the LIVE pass price (card parity: the last V
        // is the tracked figure), and a symbol with no history and no
        // live price contributes nothing - to the value AND to the flow.
        val history = mapOf("ETH" to listOf(d0.toEpochDays() to 20.0))
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "ETH;$d0;3.0;0.0",
                "BTC;$d0;1.0;0.0",   // no history, no live price
            ),
            history = history,
            livePrices = mapOf("ETH" to 25.0),
            today = d1,
        )
        assertEquals(
            listOf(
                "R;$d0;60.000000;60.000000",   // 3 ETH x 20 (history); BTC unvalued
                "R;$d1;75.000000;0.000000",    // 3 ETH x 25 (LIVE pin, not the 20)
            ),
            priced.lines,
        )
    }

    @Test
    fun negativeEurBufferCountsAsZero() {
        // EUR spent but never deposited in this export: the buffer counts
        // as 0 (the tracked figure's rule), so no day goes negative.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0, d1.toEpochDays() to 80.0))
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "BTC;$d0;1.0;0.0",
                "EUR;$d0;-100.0;0.0",
            ),
            history = history,
            livePrices = emptyMap(),
            today = d1,
        )
        assertEquals(
            listOf(
                "R;$d0;100.000000;100.000000",   // 1 BTC x 100; buffer 0, no flow
                "R;$d1;80.000000;0.000000",
            ),
            priced.lines,
        )
    }

    @Test
    fun cashFlowSignsFollowMoneyNotTokens() {
        // Pure-fiat series: the deposit is a positive external inflow,
        // the withdrawal a negative one (fiat exact, no pricing), quiet
        // days carry the balance flat.
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "EUR;$d0;100.0;0.0",   // deposit -> running balance 100
                "EUR;$d1;50.0;0.0",    // withdraw 50 -> running balance 50 (delta -50)
            ),
            history = emptyMap(),
            livePrices = emptyMap(),
            today = d2,
        )
        assertEquals(
            listOf(
                "R;$d0;100.000000;100.000000",
                "R;$d1;50.000000;-50.000000",
                "R;$d2;50.000000;0.000000",
            ),
            priced.lines,
        )
    }

    @Test
    fun internalTransferNetsToZeroCashFlow() {
        // The fiat leg minus and the token leg plus of ONE internal
        // conversion (day 2: the buffer buys 0.001 BTC at 50000 = 50
        // EUR) cancel: no external cash moved that day, so its CF is the
        // zero of the net - the point of summing the ledger.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 50000.0))
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "EUR;$d0;500.0;0.0",    // day 1: external deposit
                "BTC;$d1;0.001;0.0",    // day 2: the token leg (+50 EUR)
                "EUR;$d1;450.0;0.0",    // day 2: the fiat leg (-50 EUR)
            ),
            history = history,
            livePrices = emptyMap(),
            today = d1,
        )
        assertEquals(
            listOf(
                "R;$d0;500.000000;500.000000",   // the external deposit
                "R;$d1;500.000000;0.000000",     // internal: -50 + 50 nets
            ),
            priced.lines,
        )
    }

    @Test
    fun emptyInputYieldsNoLines() {
        val priced = ReturnSeriesBuilder.build(
            walletSeries = emptyList(),
            history = emptyMap(),
            livePrices = emptyMap(),
            today = d0,
        )
        assertEquals(emptyList<String>(), priced.lines)
        assertNull(priced.firstDay)
    }

    @Test
    fun theBackedWindowStartsWhenEstimatesFallBelowOnePercent() {
        // BTC held from day 0, its history only from day 2: days 0-1 ride
        // the first-close back-fill (all of the value) - the backed window
        // starts on day 2.
        val start = LocalDate(2026, 1, 1)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf("BTC;2026-01-01;1.000000;0.000000"),
            history = mapOf("BTC" to listOf(start.plusDays(2).toEpochDays() to 100.0)),
            livePrices = emptyMap(),
            today = start.plusDays(3),
        )
        assertEquals(start, priced.firstDay)
        assertEquals(start.plusDays(2), priced.backedFrom)
        assertEquals(listOf("2026-01-03", "2026-01-04"), priced.backedLines.map { it.split(';')[1] })
    }

    @Test
    fun estimatedDustBelowOnePercentDoesNotMoveTheWindow() {
        // A tiny DUST position without history until day 3 is < 1 % of the
        // value: the window stays at the first day.
        val start = LocalDate(2026, 1, 1)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf("BTC;2026-01-01;1.000000;0.000000", "DUST;2026-01-01;1.000000;0.000000"),
            history = mapOf(
                "BTC" to listOf(start.toEpochDays() to 1000.0),
                "DUST" to listOf(start.plusDays(3).toEpochDays() to 0.5),
            ),
            livePrices = emptyMap(),
            today = start.plusDays(4),
        )
        assertEquals(start, priced.backedFrom)
    }

    @Test
    fun nothingBackedYieldsNoBackedLines() {
        val start = LocalDate(2026, 1, 1)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf("XYZ;2026-01-01;1.000000;0.000000"),
            history = mapOf("XYZ" to listOf(start.plusDays(9).toEpochDays() to 1.0)),
            livePrices = emptyMap(),
            today = start.plusDays(2),
        )
        assertNull(priced.backedFrom)
        assertEquals(emptyList<String>(), priced.backedLines)
    }

    @Test
    fun rewardsRaiseTheValueWithoutAFlow() {
        // The running balance includes the rewards: a staking reward is
        // return, not money put in - only the bought coin is a flow.
        val start = LocalDate(2026, 1, 1)
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "BTC;2026-01-01;1.000000;0.000000",     // bought 1 BTC
                "BTC;2026-01-02;1.100000;0.100000",     // +0.1 reward
            ),
            history = mapOf("BTC" to listOf(start.toEpochDays() to 100.0)),
            livePrices = emptyMap(),
            today = start.plusDays(1),
        )
        assertEquals(
            listOf(
                "R;2026-01-01;100.000000;100.000000",
                "R;2026-01-02;110.000000;0.000000",
            ),
            priced.lines,
        )
    }

    @Test
    fun walletSeriesCountsBuysAsFlowsAndRewardsAsReturn() {
        val start = LocalDate(2026, 1, 1)
        val wallet = listOf(
            "BTC;2026-01-01;1.000000;0.000000",     // bought 1 BTC
            "BTC;2026-01-03;1.100000;0.100000",     // +0.1 reward: no flow
            "ETH;2026-01-02;5.000000;0.000000",     // another wallet: ignored
        )
        val history = mapOf("BTC" to listOf(start.toEpochDays() to 100.0, start.plusDays(2).toEpochDays() to 120.0))
        val priced = ReturnSeriesBuilder.buildWallet(wallet, "BTC", history, livePrice = 130.0, today = start.plusDays(3))
        assertEquals(start, priced.firstDay)
        assertEquals(
            listOf(
                "R;2026-01-01;100.000000;100.000000",
                "R;2026-01-02;100.000000;0.000000",
                "R;2026-01-03;132.000000;0.000000",
                "R;2026-01-04;143.000000;0.000000",
            ),
            priced.lines,
        )
    }

    @Test
    fun walletSeriesSkipsTheFiatBufferAndUnpricedWallets() {
        val wallet = listOf("EUR;2026-01-01;50.000000;0.000000", "XYZ;2026-01-01;1.000000;0.000000")
        val today = LocalDate(2026, 1, 2)
        assertEquals(emptyList<String>(), ReturnSeriesBuilder.buildWallet(wallet, "EUR", emptyMap(), 1.0, today).lines)
        assertEquals(emptyList<String>(), ReturnSeriesBuilder.buildWallet(wallet, "XYZ", emptyMap(), null, today).lines)
    }

    @Test
    fun walletWithOnlyALivePriceHasNoWindow() {
        // Held since May, but no price history: only today is priced. One
        // priced day is no window - the "since" label would name May next
        // to a 0-day span.
        val wallet = listOf("EV;2026-05-13;10.000000;10.000000")
        val today = LocalDate(2026, 12, 16)
        val priced = ReturnSeriesBuilder.buildWallet(wallet, "EV", emptyMap(), livePrice = 0.08, today = today)
        assertEquals(emptyList<String>(), priced.lines)
        assertEquals(null, priced.firstDay)
    }

    @Test
    fun benchmarkClosesCarryForwardAndNeverBackFill() {
        val day = { d: Int -> LocalDate(2026, 1, d).toEpochDays() }
        val lines = listOf("R;2026-01-01;100;100", "R;2026-01-02;100;0", "R;2026-01-03;110;0", "R;2026-01-04;120;0")
        val daily = listOf(day(2) to 10.0, day(4) to 12.5)
        assertEquals(
            listOf(
                "R;2026-01-01;100;100;-",
                "R;2026-01-02;100;0;10.000000",
                "R;2026-01-03;110;0;10.000000",
                "R;2026-01-04;120;0;12.500000",
            ),
            ReturnSeriesBuilder.withBenchmark(lines, daily),
        )
        assertEquals(lines.map { "$it;-" }, ReturnSeriesBuilder.withBenchmark(lines, emptyList()))
    }

    @Test
    fun aPurchaseWithMoneyFromOutsideIsAnInflowNotAGain() {
        // A buy the export never funded: the buffer goes negative (counted
        // as 0), so the coins' value is the day's external inflow. The
        // TWR period of that day is then flat, not a +100 % jump.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0))
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf(
                "BTC;$d0;1.0;0.0",
                "EUR;$d0;-100.0;0.0",
                "BTC;$d1;2.0;0.0",
                "EUR;$d1;-200.0;0.0",
            ),
            history = history,
            livePrices = emptyMap(),
            today = d1,
        )
        assertEquals(
            listOf(
                "R;$d0;100.000000;100.000000",
                "R;$d1;200.000000;100.000000",
            ),
            priced.lines,
        )
    }

    @Test
    fun materialUnpricedHoldingLeavesTheWindowUnbacked() {
        // BTC has no price at all and 50 % of the cost: the value is
        // fiat-only while it is held, so no day is backed until it is gone.
        val history = mapOf("ETH" to listOf(d0.toEpochDays() to 20.0))
        val series = listOf(
            "ETH;$d0;5.0;0.0",
            "BTC;$d0;1.0;0.0",
            "BTC;$d1;0.0;0.0",
        )
        val sold = ReturnSeriesBuilder.build(
            walletSeries = series,
            history = history,
            livePrices = emptyMap(),
            today = d2,
            costEur = mapOf("ETH" to 100.0, "BTC" to 100.0),
        )
        assertEquals(d1, sold.backedFrom)
        val held = ReturnSeriesBuilder.build(
            walletSeries = series.dropLast(1),
            history = history,
            livePrices = emptyMap(),
            today = d2,
            costEur = mapOf("ETH" to 100.0, "BTC" to 100.0),
        )
        assertNull(held.backedFrom)
    }

    @Test
    fun aHoldingWithOnlyALivePriceBacksOnlyTheLastDay() {
        // BTC's history is still loading: the past days would value it at 0
        // and today at its live price - its whole value as a month's profit.
        val history = mapOf("ETH" to listOf(d0.toEpochDays() to 20.0))
        val series = listOf("ETH;$d0;5.0;0.0", "BTC;$d0;1.0;0.0")
        val withCost = ReturnSeriesBuilder.build(
            walletSeries = series,
            history = history,
            livePrices = mapOf("BTC" to 30000.0, "ETH" to 20.0),
            today = d2,
            costEur = mapOf("ETH" to 100.0, "BTC" to 20000.0),
        )
        assertEquals(d2, withCost.backedFrom)
        // No cost known: the live value decides that it is material.
        val noCost = ReturnSeriesBuilder.build(
            walletSeries = series,
            history = history,
            livePrices = mapOf("BTC" to 30000.0, "ETH" to 20.0),
            today = d2,
        )
        assertEquals(d2, noCost.backedFrom)
        // Once its history is there, every day is backed.
        val loaded = ReturnSeriesBuilder.build(
            walletSeries = series,
            history = history + ("BTC" to listOf(d0.toEpochDays() to 25000.0)),
            livePrices = mapOf("BTC" to 30000.0, "ETH" to 20.0),
            today = d2,
        )
        assertEquals(d0, loaded.backedFrom)
    }

    @Test
    fun unpricedDustDoesNotBlockTheWindow() {
        val history = mapOf("ETH" to listOf(d0.toEpochDays() to 20.0))
        val priced = ReturnSeriesBuilder.build(
            walletSeries = listOf("ETH;$d0;5.0;0.0", "DUST;$d0;1000.0;0.0"),
            history = history,
            livePrices = emptyMap(),
            today = d2,
            costEur = mapOf("ETH" to 1000.0, "DUST" to 0.5),
        )
        assertEquals(d0, priced.backedFrom)
    }

    /** Bought in 2020 for 10,000; the first known close is 60,000: the return starts there, not at a made-up price. */
    @Test
    fun aWalletsReturnStartsAtItsFirstRealClose() {
        val wallet = listOf("BTC;2026-01-01;1.000000;0.000000", "BTC;2026-01-03;2.000000;0.000000")
        val first = LocalDate(2026, 1, 5)
        val history = mapOf("BTC" to listOf(first.toEpochDays() to 100.0))
        val priced = ReturnSeriesBuilder.buildWallet(wallet, "BTC", history, livePrice = 150.0, today = LocalDate(2026, 1, 7))
        assertEquals(first, priced.firstDay)
        assertEquals(
            listOf("R;2026-01-05;200.000000;0.000000", "R;2026-01-06;200.000000;0.000000", "R;2026-01-07;300.000000;0.000000"),
            priced.lines,
        )
    }

    @Test
    fun theSeriesNamesItsEstimatedDaysAndItsHoldingsWithoutHistory() {
        val wallet = listOf("BTC;2026-01-01;1.000000;0.000000", "AMZN;2026-01-01;2.000000;0.000000")
        val history = mapOf("BTC" to listOf(LocalDate(2026, 1, 3).toEpochDays() to 100.0))
        val priced = ReturnSeriesBuilder.build(wallet, history, mapOf("BTC" to 100.0, "AMZN" to 50.0), LocalDate(2026, 1, 5))
        assertEquals(LocalDate(2026, 1, 2), priced.estimatedUntil)
        assertEquals(100.0, priced.liveOnlyEur, 1e-9)
    }

    @Test
    fun aPurchaseCountsTheEurPaid() {
        // 1 BTC at 100, one more for 120 at a close of 100: the 20 are a loss of that day.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0))
        val series = listOf("BTC;$d0;1.0;0.0", "BTC;$d1;2.0;0.0")
        val paid = ReturnSeriesBuilder.paidPerDay(listOf("$d0;100.0", "$d1;120.0"), emptyList(), listOf("BTC"), history, emptyMap())
        val priced = ReturnSeriesBuilder.build(series, history, emptyMap(), d1, paid = paid)
        assertEquals(
            listOf("R;$d0;100.000000;100.000000", "R;$d1;200.000000;120.000000"),
            priced.lines,
        )
    }

    @Test
    fun aPurchaseFromTheCashIsNoPaymentButItsSpreadALoss() {
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0))
        val series = listOf("EUR;$d0;500.0;0.0", "BTC;$d1;1.0;0.0", "EUR;$d1;390.0;0.0")
        val paid = ReturnSeriesBuilder.paidPerDay(listOf("$d1;110.0"), emptyList(), listOf("BTC"), history, emptyMap())
        val priced = ReturnSeriesBuilder.build(series, history, emptyMap(), d1, paid = paid)
        assertEquals(
            listOf("R;$d0;500.000000;500.000000", "R;$d1;490.000000;0.000000"),
            priced.lines,
        )
    }

    @Test
    fun aHoldingWithoutHistoryStaysAtItsClose() {
        // Priced today only: its payment is neither in the value before nor in the money paid.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0))
        assertEquals(listOf("BTC"), ReturnSeriesBuilder.paidCurrencies(listOf("BTC", "EUR", "USD", "NEW"), history))
        val series = listOf("BTC;$d0;1.0;0.0", "NEW;$d1;3.0;0.0")
        val priced = ReturnSeriesBuilder.build(series, history, mapOf("NEW" to 5.0), d1, paid = mapOf(d0 to 90.0))
        assertEquals(
            listOf("R;$d0;100.000000;90.000000", "R;$d1;115.000000;15.000000"),
            priced.lines,
        )
    }

    @Test
    fun coinsMovedInWithoutACostCountAtTheirClose() {
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0))
        val paid = ReturnSeriesBuilder.paidPerDay(listOf("$d0;50.0"), listOf("BTC;$d0;2.0;30.0", "ETH;$d0;9.0;9.0"), listOf("BTC"), history, emptyMap())
        assertEquals(mapOf(d0 to 280.0), paid)
    }

    @Test
    fun theInvestedLinesLeaveTheCashOut() {
        // 500 cash first; a day later 110 of it buy 1 BTC at a close of 100.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 100.0, d2.toEpochDays() to 120.0))
        val series = listOf("EUR;$d0;500.0;0.0", "BTC;$d1;1.0;0.0", "EUR;$d1;390.0;0.0")
        val priced = ReturnSeriesBuilder.build(series, history, emptyMap(), d2, paid = mapOf(d1 to 110.0))
        assertEquals("R;$d2;510.000000;0.000000", priced.lines.last())
        val invested = priced.invested!!
        assertEquals(d1, invested.firstDay)
        assertEquals(d1, invested.backedFrom)
        assertEquals(listOf("R;$d1;100.000000;110.000000", "R;$d2;120.000000;0.000000"), invested.lines)
    }

    @Test
    fun cashDoesNotHideAnEstimatedHolding() {
        // Beside 1000000 cash the guessed 100 are nothing, of what is invested they are all.
        val history = mapOf("BTC" to listOf(d1.toEpochDays() to 100.0))
        val series = listOf("EUR;$d0;1000000.0;0.0", "BTC;$d0;1.0;0.0")
        val priced = ReturnSeriesBuilder.build(series, history, emptyMap(), d2, paid = mapOf(d0 to 100.0))
        assertEquals(d0, priced.backedFrom)
        assertEquals(d1, priced.invested!!.backedFrom)
    }

    @Test
    fun onlyCashIsNothingInvested() {
        val cash = ReturnSeriesBuilder.build(listOf("EUR;$d0;5.0;0.0", "USD;$d0;5.0;0.0"), emptyMap(), mapOf("USD" to 0.9), d1)
        assertNull(cash.invested)
    }

    @Test
    fun aPayoutIsMoneyTheInvestmentGave() {
        // The fund falls by the 3 a share it paid: no loss. The cash account's lines stay as they are.
        val isin = "IE00B3XXRP09"
        val history = mapOf(isin to listOf(d0.toEpochDays() to 100.0, d1.toEpochDays() to 97.0))
        val series = listOf("$isin;$d0;10.0;0.0", "EUR;$d1;30.0;0.0")
        val priced = ReturnSeriesBuilder.build(series, history, emptyMap(), d1, paid = mapOf(d0 to 1000.0), payouts = mapOf(d1 to 30.0))
        assertEquals(listOf("R;$d0;1000.000000;1000.000000", "R;$d1;970.000000;-30.000000"), priced.invested!!.lines)
        assertEquals("R;$d1;1000.000000;30.000000", priced.lines.last())
    }

    @Test
    fun aFullyPricedStartOpensWithTheEmptyDayBefore() {
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 970.0))
        val priced = ReturnSeriesBuilder.build(listOf("BTC;$d0;1.0;0.0"), history, emptyMap(), d1, paid = mapOf(d0 to 1000.0))
        val before = LocalDate.fromEpochDays(d0.toEpochDays() - 1)
        assertEquals("R;$before;0.000000;0.000000;C0.000000", priced.invested!!.backedLines.first())
        assertEquals(3, priced.invested.backedLines.size)
        // Prices that start later: what was paid before them is not the window's.
        val late = ReturnSeriesBuilder.build(
            listOf("BTC;$d0;1.0;0.0"), mapOf("BTC" to listOf(d1.toEpochDays() to 970.0)), emptyMap(), d2, paid = mapOf(d0 to 1000.0),
        )
        assertEquals("R;$d1;970.000000;0.000000", late.invested!!.backedLines.first())
    }

    @Test
    fun aDayThatEndsWithNothingHeldSaysSoAndWhatWasPaidIn() {
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 500.0))
        val series = listOf("BTC;$d0;1.0;0.0", "BTC;$d1;0.0;0.0")
        val priced = ReturnSeriesBuilder.build(
            series, history, emptyMap(), d2, paid = mapOf(d0 to 500.0, d1 to 10.0), paidIn = mapOf(d0 to 500.0, d1 to 1000.0),
        )
        assertEquals(
            listOf("R;$d0;500.000000;500.000000", "R;$d1;0.000000;10.000000;C1000.000000", "R;$d2;0.000000;0.000000;C0.000000"),
            priced.invested!!.lines,
        )
    }

    @Test
    fun theBenchmarkColumnComesBeforeTheEmptyDaysMark() {
        val lines = ReturnSeriesBuilder.withBenchmark(listOf("R;$d0;0.0;0.0;C0.0", "R;$d1;1.0;1.0"), listOf(d0.toEpochDays() to 5.0))
        assertEquals(listOf("R;$d0;0.0;0.0;5.000000;C0.0", "R;$d1;1.0;1.0;5.000000"), lines)
    }

    @Test
    fun cashDoesNotHideACoinWithoutAHistory() {
        // XYZ came in without a cost and is priced today only: 500 beside 1000 invested, whatever the cash.
        val history = mapOf("BTC" to listOf(d0.toEpochDays() to 1000.0))
        val series = listOf("EUR;$d0;100000.0;0.0", "BTC;$d0;1.0;0.0", "XYZ;$d0;10.0;0.0")
        val priced = ReturnSeriesBuilder.build(series, history, mapOf("XYZ" to 50.0), d2, paid = mapOf(d0 to 1000.0))
        assertEquals(d0, priced.backedFrom)
        assertEquals(d2, priced.invested!!.backedFrom)
    }

    @Test
    fun payoutsCountForTheHeldSecuritiesOfTheScopeOnly() {
        val rows = listOf("2025-03-01;IE00B4L5Y983;10", "2025-03-01;IE00B4L5Y983;2.5", "2025-04-01;US0378331005;7", "2025-04-02;IE00B4L5Y983;NaN", "x;IE00B4L5Y983;1")
        assertEquals(mapOf(LocalDate(2025, 3, 1) to 12.5), ReturnSeriesBuilder.payoutsPerDay(rows, listOf("IE00B4L5Y983", "BTC")))
        assertEquals(emptyMap(), ReturnSeriesBuilder.payoutsPerDay(rows, listOf("BTC")))
    }
}
