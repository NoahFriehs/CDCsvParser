package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.DailyPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.IntradayFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.IntradayPricing
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.OverlaySeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PriceSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletWindow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.alignOverlay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketKey
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketStartDate
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketize
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.compactEuro
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.cumulative
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.flattenIntraday
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.hasRewardActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.historicalStockSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.historicalWindowState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.intradayFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.intradayGridStart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.intradaySpentCumulative
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.intradayWindow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.limitRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseDailySeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseSubDailySpent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletWindows
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.timeFrameFromStored
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.toEpochSecond
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.walletIntradayValueSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.walletValueSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.windowKeyOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.windowedSpentFlow
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.minusYears
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure-logic tests for the overview chart panel data. */
class ChartDataTest {


    private fun d(day: Int) = LocalDate.parse("2025-03-${day.toString().padStart(2, '0')}")

    @Test
    fun `parse splits the four series and skips malformed lines`() {
        val parsed = parseDailySeries(
            listOf(
                "spent;2025-03-01;100.000000",
                "value;2025-03-01;250.000000",
                "pl;2025-03-01;150.000000",
                "bonus;2025-03-01;0.000000",
                "spent;2025-03-02;-20.000000",
                "nonsense;2025-03-02;5",
                "spent;not-a-date;5",
                "spent;2025-03-03;oops",
                "spent",
            ),
        )
        assertEquals(ChartSeries.coreSeries.size, parsed.size)
        assertEquals(2, parsed[ChartSeries.INVESTED]!!.size) // malformed 3rd row skipped
        assertEquals(1, parsed[ChartSeries.VALUE]!!.size)
        assertEquals(100.0, parsed[ChartSeries.INVESTED]!!.first().value, 1e-9)
        assertEquals(-20.0, parsed[ChartSeries.INVESTED]!!.last().value, 1e-9)
    }

    @Test
    fun `empty input gives empty maps`() {
        assertTrue(parseDailySeries(emptyList()).isEmpty())
        assertTrue(bucketize(emptyList(), TimeFrame.MONTH, true).isEmpty())
    }

    // The 1-day frame - one bucket per calendar day (the core's
    // native resolution), full history, no windowing.
    @Test
    fun dayFrameBucketizesOneBucketPerCalendarDay() {
        val points = listOf(
            DailyPoint(day(2026, 1, 15), 1.0),
            DailyPoint(day(2026, 1, 16), 2.0),
            DailyPoint(day(2026, 1, 16), 3.0), // same day, second entry
            DailyPoint(day(2026, 2, 1), 4.0),
        )
        // Flow: same-day entries SUM within the day bucket.
        val flow = bucketize(points, TimeFrame.DAY, isFlow = true)
        assertEquals(
            listOf(
                ChartPoint("2026-01-15", 1.0),
                ChartPoint("2026-01-16", 5.0),
                ChartPoint("2026-02-01", 4.0),
            ),
            flow,
        )
        // Stock: the LAST value of the day wins.
        val stock = bucketize(points, TimeFrame.DAY, isFlow = false)
        assertEquals(
            listOf(
                ChartPoint("2026-01-15", 1.0),
                ChartPoint("2026-01-16", 3.0),
                ChartPoint("2026-02-01", 4.0),
            ),
            stock,
        )
    }

    @Test
    fun dayFrameKeyStartLabelRoundTrip() {
        assertEquals("2026-02-10", bucketKey(day(2026, 2, 10), TimeFrame.DAY))
        assertEquals(day(2026, 2, 10), bucketStartDate("2026-02-10", TimeFrame.DAY))
        assertNull(bucketStartDate("garbage", TimeFrame.DAY))
        // The label is the device-locale SHORT date - locale-neutral in
        // digits, so assert the day/month/year parts are all present.
        val label = bucketLabel("2026-02-10", TimeFrame.DAY)
        assertTrue(label.contains("10"), "label should contain 10: $label")
        assertTrue(label.contains("2"), "label should contain 2: $label")
        assertTrue(label.contains("26"), "label should contain 26: $label")
    }

    @Test
    fun intradayFifteenMinuteLabelCarriesTheDate() {
        // Both intraday frames show date + time ("MM-dd HH:mm"): the 15 m
        // frame spans a week, so a dateless clock time read like one day.
        assertEquals("10/16 06:30", bucketLabel("2026-10-16 06:30", TimeFrame.MINUTES_15))
        // Same date shape as the 6 h frame (unchanged behavior).
        assertEquals("10/16 06:00", bucketLabel("2026-10-16 06:00", TimeFrame.HOURS_6))
        // A malformed key keeps the raw-key fallback.
        assertEquals("garbage", bucketLabel("garbage", TimeFrame.MINUTES_15))
    }

    @Test
    fun dayFrameHistoricalSeriesRunsPerCalendarDay() {
        // One wallet, one symbol, history covering 2026-01-15..17, live price
        // for the pin day.
        val wallet = mapOf(
            "BTC" to listOf(
                WalletDay(day(2026, 1, 15), 2.0, 0.0),
                WalletDay(day(2026, 1, 16), 2.5, 0.0),
                WalletDay(day(2026, 1, 17), 3.0, 5.0),
            ),
        )
        val prices = mapOf(
            "BTC" to PriceSeries(
                listOf(ed(2026, 1, 15) to 100.0, ed(2026, 1, 16) to 102.0, ed(2026, 1, 17) to 104.0),
            ),
        )
        val series = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.DAY, day(2026, 1, 17),
            mapOf("BTC" to 104.0),
        )
        // One point per day (15, 16, 17 = pin day, pinned live).
        assertEquals(listOf("2026-01-15", "2026-01-16", "2026-01-17"), series.value.map { it.key })
        assertEquals(listOf(200.0, 255.0, 312.0), series.value.map { it.value })
    }

    @Test
    fun `flow series sums per month bucket`() {
        val points = listOf(
            DailyPoint(d(1), 100.0),
            DailyPoint(d(15), -20.0),
            DailyPoint(d(28), 5.0),
            DailyPoint(LocalDate.parse("2025-04-02"), 75.0),
        )
        val bucketed = bucketize(points, TimeFrame.MONTH, isFlow = true)
        assertEquals(
            listOf(ChartPoint("2025-03", 85.0), ChartPoint("2025-04", 75.0)),
            bucketed,
        )
    }

    @Test
    fun `stock series takes the last day of each bucket`() {
        val points = listOf(
            DailyPoint(d(1), 100.0),
            DailyPoint(d(15), 120.0),
            DailyPoint(d(28), 90.0),
            DailyPoint(LocalDate.parse("2025-04-02"), 300.0),
        )
        val bucketed = bucketize(points, TimeFrame.MONTH, isFlow = false)
        assertEquals(
            listOf(ChartPoint("2025-03", 90.0), ChartPoint("2025-04", 300.0)),
            bucketed,
        )
    }

    @Test
    fun `week buckets follow the ISO-8601 week and survive the year boundary`() {
        // 2025-12-29 (Mon) starts ISO week 2026-W01 - the year of a week
        // point is the week's year, not the calendar year.
        val points = listOf(
            DailyPoint(LocalDate.parse("2025-12-29"), 10.0),
            DailyPoint(LocalDate.parse("2025-12-30"), 20.0),
            DailyPoint(LocalDate.parse("2025-12-31"), 15.0),
            DailyPoint(LocalDate.parse("2026-01-01"), 40.0),
            DailyPoint(LocalDate.parse("2026-01-05"), 50.0),
        )
        val bucketed = bucketize(points, TimeFrame.WEEK, isFlow = false)
        // 29.12-01.04 (Mon-Sun) is one ISO week (2026-W01); 05.01 starts W02.
        assertEquals(
            listOf(ChartPoint("2026-W01", 40.0), ChartPoint("2026-W02", 50.0)),
            bucketed,
        )
    }

    @Test
    fun `quarter and year buckets group correctly`() {
        val points = listOf(
            DailyPoint(LocalDate.parse("2025-01-15"), 1.0),
            DailyPoint(LocalDate.parse("2025-03-31"), 2.0),
            DailyPoint(LocalDate.parse("2025-04-01"), 3.0),
            DailyPoint(LocalDate.parse("2025-06-30"), 4.0),
            DailyPoint(LocalDate.parse("2026-02-01"), 5.0),
        )
        val quarters = bucketize(points, TimeFrame.QUARTER, isFlow = false)
        assertEquals(
            listOf(
                ChartPoint("2025-Q1", 2.0),
                ChartPoint("2025-Q2", 4.0),
                ChartPoint("2026-Q1", 5.0),
            ),
            quarters,
        )
        val years = bucketize(points, TimeFrame.YEAR, isFlow = true)
        assertEquals(
            listOf(ChartPoint("2025", 10.0), ChartPoint("2026", 5.0)),
            years,
        )
    }

    @Test
    fun `bucket keys stay chronological for ascending input`() {
        // Across a year/ISO-week boundary the keys must not sort backwards.
        val points = (1..120).map { DailyPoint(LocalDate.parse("2025-09-01").plusDays(it.toLong()), 1.0) }
        val bucketed = bucketize(points, TimeFrame.WEEK, isFlow = true)
        val keys = bucketed.map { it.key }
        assertEquals(keys, keys.sorted())
    }

    // ------------------------------------------------------------ Historical ----
    // Historical (point-in-time) pricing of the stock chart series.

    private fun day(y: Int, m: Int, d: Int) = LocalDate(y, m, d)
    private fun ed(y: Int, m: Int, d: Int) = LocalDate(y, m, d).toEpochDays()

    @Test
    fun `wallet series parsing splits per currency and skips malformed lines`() {
        val parsed = parseWalletSeries(
            listOf(
                "BTC;2023-01-05;1.000000;0.000000",
                "BTC;2023-06-10;0.500000;0.000000",
                "ETH;2023-03-01;2.000000;2.000000",
                "no-semicolon",
                "BAD;not-a-date;1;1",
                "BAD;2023-01-01;oops;1",
            ),
        )
        assertEquals(2, parsed.size)
        assertEquals(2, parsed["BTC"]!!.size)
        assertEquals(WalletDay(day(2023, 6, 10), 0.5, 0.0), parsed["BTC"]!!.last())
        assertEquals(2.0, parsed["ETH"]!!.single().bonus, 1e-12)
    }

    @Test
    fun `price lookup is on-or-before with backfill before the first point`() {
        val series = PriceSeries(listOf(ed(2023, 1, 1) to 1.0, ed(2023, 1, 3) to 3.0))
        assertEquals(1.0, series.priceAt(ed(2023, 1, 1) - 1)!!, 1e-12) // backfill first
        assertEquals(1.0, series.priceAt(ed(2023, 1, 1))!!, 1e-12)
        assertEquals(1.0, series.priceAt(ed(2023, 1, 2))!!, 1e-12)  // last at or before
        assertEquals(3.0, series.priceAt(ed(2023, 1, 3))!!, 1e-12)
        assertEquals(3.0, series.priceAt(ed(2023, 1, 3) + 99)!!, 1e-12)
        assertNull(PriceSeries(emptyList()).priceAt(ed(2023, 1, 1)))
    }

    @Test
    fun `stock series values each bucket with the prices of its end date`() {
        // BTC bought in January, half sold into a price rise in June;
        // ETH earned as bonus in March. Today's bucket is pinned to the
        // live prices (card parity).
        val wallet =
            mapOf(
                "BTC" to listOf(
                    WalletDay(day(2023, 1, 5), 1.0, 0.0),
                    WalletDay(day(2023, 6, 10), 0.5, 0.0),
                ),
                "ETH" to listOf(WalletDay(day(2023, 3, 1), 2.0, 2.0)),
            )
        val prices =
            mapOf(
                "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 20000.0, ed(2023, 6, 1) to 30000.0)),
                "ETH" to PriceSeries(listOf(ed(2023, 3, 1) to 100.0)),
            )
        val spent =
            listOf(
                DailyPoint(day(2023, 1, 6), 100.0),
                DailyPoint(day(2023, 6, 10), -20.0),
            )
        val (value, pl, bonus) = historicalStockSeries(
            wallet, prices, spent, TimeFrame.MONTH, day(2023, 7, 15),
            currentPrices = mapOf("BTC" to 30000.0, "ETH" to 120.0),
        )
        assertEquals(listOf("2023-01", "2023-02", "2023-03", "2023-04", "2023-05", "2023-06", "2023-07"), value.map { it.key })
        // January/February: 1 BTC at the January price; ETH arrives in March.
        assertEquals(20000.0, value[0].value, 1e-6)
        assertEquals(20000.0, value[1].value, 1e-6)
        assertEquals(20200.0, value[2].value, 1e-6)   // + 2 ETH x 100
        // June: 0.5 BTC at the June price + ETH
        assertEquals(15200.0, value[5].value, 1e-6)
        // July (still open): pinned to the LIVE prices.
        assertEquals(0.5 * 30000.0 + 2.0 * 120.0, value[6].value, 1e-6)
        // P/L = value - cumulative spent (100 in January, -20 in June).
        assertEquals(19900.0, pl[0].value, 1e-6)
        assertEquals(15120.0, pl[5].value, 1e-6)
        assertEquals(15240.0 - 80.0, pl[6].value, 1e-6)
        // Bonus follows the ETH bonus with the same pricing.
        assertEquals(0.0, bonus[0].value, 1e-9)
        assertEquals(200.0, bonus[5].value, 1e-6)
        assertEquals(240.0, bonus[6].value, 1e-6)
    }

    @Test
    fun `positions before the first price point use the first known price`() {
        // LUNA held since January, CoinGecko data only from May: the early
        // buckets backfill the first known price instead of showing 0.
        val wallet = mapOf("LUNA" to listOf(WalletDay(day(2023, 1, 2), 5.0, 0.0)))
        val prices = mapOf("LUNA" to PriceSeries(listOf(ed(2023, 5, 1) to 0.01)))
        val (value, _, _) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 5, 10),
        )
        assertEquals(listOf("2023-01", "2023-02", "2023-03", "2023-04", "2023-05"), value.map { it.key })
        value.forEach { assertEquals(0.05, it.value, 1e-9) }
    }

    @Test
    fun `symbols without any history contribute zero`() {
        val wallet = mapOf("DOGE" to listOf(WalletDay(day(2023, 1, 2), 100.0, 0.0)))
        val (value, pl, bonus) = historicalStockSeries(
            wallet, emptyMap(), emptyList(), TimeFrame.MONTH, day(2023, 1, 20),
        )
        assertEquals(1, value.size)
        assertEquals(0.0, value[0].value, 1e-12)
        assertEquals(0.0, pl[0].value, 1e-12)
        assertEquals(0.0, bonus[0].value, 1e-12)
    }

    @Test
    fun `week buckets are ISO weeks and stay chronological`() {
        // 2023-03-06 is the Monday of ISO week 10, 2023-03-13 of week 11.
        val wallet = mapOf(
            "BTC" to listOf(
                WalletDay(day(2023, 3, 6), 1.0, 0.0),
                WalletDay(day(2023, 3, 9), 2.0, 0.0),
                WalletDay(day(2023, 3, 13), 3.0, 0.0),
            ),
        )
        val prices = mapOf("BTC" to PriceSeries(listOf(ed(2023, 3, 1) to 10.0)))
        val (value, _, _) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.WEEK, day(2023, 3, 15),
        )
        assertEquals(listOf("2023-W10", "2023-W11"), value.map { it.key })
        assertEquals(20.0, value[0].value, 1e-9)   // 2 BTC held as of W10 end
        assertEquals(30.0, value[1].value, 1e-9)   // 3 BTC, open week pinned at today
    }

    @Test
    fun `buckets before the real-history start are counted as estimated`() {
        // Wallet active since January, price history only from June: the
        // Jan..May buckets ride the first-price back-fill (estimate); the
        // open last bucket is pinned to live prices and stays real.
        val wallet =
            mapOf("BTC" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) })
        val prices =
            mapOf("BTC" to PriceSeries(listOf(ed(2023, 6, 1) to 20000.0, ed(2023, 7, 1) to 25000.0)))
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
            currentPrices = mapOf("BTC" to 25000.0),
        )
        assertEquals(7, value.size)
        assertEquals(5, estimatedCount)   // Jan, Feb, Mar, Apr, May
    }

    @Test
    fun `a dust coin with late history does not dash the line`() {
        // BTC (real history all year) carries the value; DUST is held all
        // year too but has its first real close only in June and is worth
        // ~0.1 % of the bucket: a rounding error must not mark Jan..May.
        val wallet = mapOf(
            "BTC" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
            "DUST" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
        )
        val prices = mapOf(
            "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 1000.0)),
            "DUST" to PriceSeries(listOf(ed(2023, 6, 1) to 1.0)),
        )
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        assertEquals(7, value.size)
        assertEquals(0, estimatedCount)
    }

    @Test
    fun `a material coin with late history still dashes the line`() {
        // ALT is ~5 % of the value and has no real close before June: the
        // Jan..May buckets ride its back-filled price - an estimate.
        val wallet = mapOf(
            "BTC" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
            "ALT" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
        )
        val prices = mapOf(
            "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 1000.0)),
            "ALT" to PriceSeries(listOf(ed(2023, 6, 1) to 50.0)),
        )
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        assertEquals(7, value.size)
        assertEquals(5, estimatedCount)
    }

    @Test
    fun `a later-listed symbol does not mark the buckets before its purchase as estimated`() {
        // FUND_A held all year with history since January; FUND_B listed
        // (first price) and bought only in May. The Jan..Apr buckets carry
        // FUND_A alone at real prices - nothing to estimate.
        val wallet = mapOf(
            "FUND_A" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
            "FUND_B" to listOf(WalletDay(day(2023, 5, 10), 2.0, 0.0)),
        )
        val prices = mapOf(
            "FUND_A" to PriceSeries(listOf(ed(2023, 1, 1) to 100.0)),
            "FUND_B" to PriceSeries(listOf(ed(2023, 5, 1) to 50.0)),
        )
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        assertEquals(7, value.size)
        assertEquals(0, estimatedCount)
    }

    @Test
    fun `a held symbol without any price series is unvalued - not estimated`() {
        // FUND has real history; the unlisted ELTIF has none at all - it adds
        // nothing to the value and must not dash the buckets it is held in.
        val wallet = mapOf(
            "FUND" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
            "ELTIF" to listOf(WalletDay(day(2023, 2, 2), 5.0, 0.0), WalletDay(day(2023, 5, 2), 0.0, 0.0)),
        )
        val prices = mapOf("FUND" to PriceSeries(listOf(ed(2023, 1, 1) to 100.0)))
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        assertEquals(100.0, value[2].value, 1e-9)   // March: FUND only
        assertEquals(0, estimatedCount)
    }

    @Test
    fun `an estimated bucket after a real one keeps the dashed prefix through it`() {
        // BTC held Jan..Feb with real history; ETH bought in March but its
        // history starts in May: March and April are estimates, so the
        // dashed prefix runs through April.
        val wallet = mapOf(
            "BTC" to listOf(WalletDay(day(2023, 1, 2), 1.0, 0.0), WalletDay(day(2023, 2, 2), 0.0, 0.0)),
            "ETH" to listOf(WalletDay(day(2023, 3, 2), 1.0, 0.0)),
        )
        val prices = mapOf(
            "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 20000.0)),
            "ETH" to PriceSeries(listOf(ed(2023, 5, 1) to 1800.0)),
        )
        val (value, _, _, estimatedCount) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        assertEquals(7, value.size)
        assertEquals(4, estimatedCount)   // Jan, Feb real but before the last estimate (Apr)
    }

    @Test
    fun `no history at all - only the pinned bucket is real`() {
        val wallet =
            mapOf("BTC" to listOf(WalletDay(day(2023, 1, 2), 1.0, 0.0)))
        val (_, _, _, estimatedCount) = historicalStockSeries(
            wallet, emptyMap(), emptyList(), TimeFrame.MONTH, day(2023, 1, 20),
        )
        assertEquals(0, estimatedCount)   // single bucket IS the pinned one
    }

    @Test
    fun `empty wallet series yields empty stock series`() {
        val (value, pl, bonus) = historicalStockSeries(
            emptyMap(), emptyMap(), emptyList(), TimeFrame.MONTH, day(2023, 1, 15),
        )
        assertTrue(value.isEmpty() && pl.isEmpty() && bonus.isEmpty())
    }

    // ----------------------------------------------------------------
    // bucketStartDate (inverse of bucketKey) + limitRange
    // ----------------------------------------------------------------

    @Test
    fun `bucketStartDate inverts month quarter year keys`() {
        assertEquals(day(2025, 3, 1), bucketStartDate("2025-03", TimeFrame.MONTH))
        assertEquals(day(2025, 4, 1), bucketStartDate("2025-Q2", TimeFrame.QUARTER))
        assertEquals(day(2025, 10, 1), bucketStartDate("2025-Q4", TimeFrame.QUARTER))
        assertEquals(day(2025, 1, 1), bucketStartDate("2025", TimeFrame.YEAR))
        assertNull(bucketStartDate("garbage", TimeFrame.MONTH))
        assertNull(bucketStartDate("2025-13", TimeFrame.MONTH))
    }

    @Test
    fun `bucketStartDate inverts week keys incl the ISO edge cases`() {
        // The week is owned by its Thursday: every day of an ISO week must
        // map to the Monday of that week.
        for (offset in 0..6) {
            val anyDay = LocalDate.parse("2025-03-03").plusDays(offset.toLong()) // Mon 2025-03-03 .. Sun
            val key = bucketKey(anyDay, TimeFrame.WEEK)
            assertEquals(anyDay.minusDays((anyDay.dayOfWeek.isoDayNumber - 1).toLong()), bucketStartDate(key, TimeFrame.WEEK))
        }
        // 2020-W53: the only 53-week year of the 2015-2070 range. Its last
        // week is Mon 2020-12-28 .. Sun 2021-01-03; the key uses the ISO
        // year (2020) even though the Sunday is in January 2021.
        assertEquals("2020-W53", bucketKey(day(2020, 12, 30), TimeFrame.WEEK))
        val w53Monday = bucketStartDate("2020-W53", TimeFrame.WEEK)
        assertEquals(day(2020, 12, 28), w53Monday)
        assertEquals(day(2021, 1, 3), w53Monday?.plusDays(6))
        // Week 1 of a year that starts on a Thursday (2021): Mon 2021-01-04.
        assertEquals("2021-W01", bucketKey(day(2021, 1, 5), TimeFrame.WEEK))
        assertEquals(day(2021, 1, 4), bucketStartDate("2021-W01", TimeFrame.WEEK))
        // A Wednesday that belongs to the PREVIOUS ISO year's week: Sun
        // 2021-01-03 is owned by the Thursday 2020-12-31 -> 2020-W53, and
        // Jan 1/2 2021 (Fri/Sat) too.
        assertEquals("2020-W53", bucketKey(day(2021, 1, 2), TimeFrame.WEEK))
        assertEquals(day(2020, 12, 28), bucketStartDate(bucketKey(day(2021, 1, 2), TimeFrame.WEEK), TimeFrame.WEEK))
    }

    @Test
    fun `bucketStartDate round-trips for every daily bucket over a year span`() {
        for (offset in 0 until 400) {
            val date = day(2024, 1, 1).plusDays(offset.toLong())
            for (frame in TimeFrame.entries) {
                val key = bucketKey(date, frame)
                val start = bucketStartDate(key, frame) ?: continue
                assertTrue(start <= date, "$date $frame: start after date")
                // The bucket's start must re-key to the same bucket.
                assertEquals(key, bucketKey(start, frame), "$date $frame")
            }
        }
    }

    @Test
    fun `limitRange keeps buckets starting inside the window`() {
        val points = (0 until 8).map { ChartPoint("2025-${(it + 1).toString().padStart(2, '0')}", it.toDouble()) } // Jan..Aug 2025
        // No window = identity (same instance pair values).
        val (all, allEst) = limitRange(points, 0, TimeFrame.MONTH, null, null)
        assertEquals(points, all)
        assertEquals(0, allEst)

        // Start-only: from April keeps Apr..Aug.
        val (from, _) = limitRange(points, 0, TimeFrame.MONTH, day(2025, 4, 1), null)
        assertEquals(listOf("2025-04", "2025-05", "2025-06", "2025-07", "2025-08"), from.map { it.key })

        // Both bounds: Mar..May.
        val (win, _) = limitRange(points, 0, TimeFrame.MONTH, day(2025, 3, 1), day(2025, 5, 31))
        assertEquals(listOf("2025-03", "2025-04", "2025-05"), win.map { it.key })

        // A window before the data ends up empty (the "no data" text shows).
        val (none, _) = limitRange(points, 0, TimeFrame.MONTH, day(2020, 1, 1), day(2020, 12, 31))
        assertTrue(none.isEmpty())
    }

    @Test
    fun `limitRange adjusts the leading estimated count`() {
        val points = (0 until 6).map { ChartPoint("2025-${(it + 1).toString().padStart(2, '0')}", it.toDouble()) }
        // The first 3 buckets are estimated.
        val (kept, keptEst) = limitRange(points, 3, TimeFrame.MONTH, day(2025, 3, 1), null)
        assertEquals(listOf("2025-03", "2025-04", "2025-05", "2025-06"), kept.map { it.key })
        // March (index 2) was the last estimated bucket that survived.
        assertEquals(1, keptEst)

        // Cutting OFF all estimated buckets -> 0.
        val (kept2, keptEst2) = limitRange(points, 3, TimeFrame.MONTH, day(2025, 4, 1), null)
        assertEquals(0, keptEst2)
        assertTrue(kept2.isNotEmpty())
    }

    @Test
    fun `the rewards tile shows only with a non-zero reward day`() {
        // Not posted yet = unknown: no tile (no 0.00 € flash).
        assertFalse(hasRewardActivity(emptyList()))
        assertFalse(hasRewardActivity(listOf("spent;2026-03-15;50.0", "bonus;2026-03-15;0.0")))
        assertTrue(hasRewardActivity(listOf("bonus;2026-03-15;0.0", "bonus;2026-03-16;1.5")))
    }

    @Test
    fun `preset ranges are start-only limits relative to today`() {
        val today = day(2025, 6, 15)
        assertNull(ChartRange.ALL.startDate(today))
        assertEquals(day(2025, 3, 15), ChartRange.THREE_MONTHS.startDate(today))
        assertEquals(day(2024, 12, 15), ChartRange.SIX_MONTHS.startDate(today))
        assertEquals(day(2024, 6, 15), ChartRange.ONE_YEAR.startDate(today))
        assertEquals(day(2023, 6, 15), ChartRange.TWO_YEARS.startDate(today))
        assertEquals(day(2020, 6, 15), ChartRange.FIVE_YEARS.startDate(today))
        assertEquals(day(2025, 6, 8), ChartRange.ONE_WEEK.startDate(today))
        assertEquals(day(2025, 5, 15), ChartRange.ONE_MONTH.startDate(today))
        assertEquals(day(2025, 1, 1), ChartRange.YEAR_TO_DATE.startDate(today))
        // On Jan 1 the year to date is that one day.
        assertEquals(day(2026, 1, 1), ChartRange.YEAR_TO_DATE.startDate(day(2026, 1, 1)))
        assertEquals(ChartRange.ALL, ChartRange.presets.last())
    }

    // ------------------------------------------------------------------
    // The sub-daily (intraday) pure functions.

    @Test
    fun subDailyWindowKeyParsesToEpochSecond() {
        assertEquals(86_400L + 6 * 3600L, toEpochSecond("1970-01-02 06:00"))
        assertEquals(86_400L + 2 * 60L, toEpochSecond("1970-01-02 00:02"))
        assertEquals(-1L, toEpochSecond("1970-01-02 25:00"))
        assertEquals(-1L, toEpochSecond("16:00;3.5"))
        assertEquals(-1L, toEpochSecond("1970-02-30 06:00")) // invalid calendar day
    }

    @Test
    fun subDailyRowParsersSkipMalformedLines() {
        val wallet = parseWalletWindows(
            listOf(
                "EUR;1970-01-02 06:00;2.5;-0.25",
                "BTC;1970-01-02 06:00;0.01;0",
                "BTC;1970-01-02 12:00;0.02;0.5",
                "BTC;garbled",
                "EUR;garbled;1;2",
            ),
        )
        assertEquals(setOf("EUR", "BTC"), wallet.keys)
        assertEquals(1, wallet["EUR"]!!.size)
        assertEquals(2, wallet["BTC"]!!.size)
        assertEquals(0.02, wallet["BTC"]!![1].balance, 1e-9)
        assertEquals(0.5, wallet["BTC"]!![1].bonus, 1e-9)

        val spent = parseSubDailySpent(
            listOf("1970-01-02 06:00;-10.5", "1970-01-02 12:00;3", "garbled", "1970-01-02 18:00;NaN"),
        )
        assertEquals(2, spent.size)
        assertEquals(-10.5, spent[0].value, 1e-9)
        assertEquals("1970-01-02 12:00", spent[1].key)
    }

    @Test
    fun flattenIntradayHoldsLastRefinedPricePerWindow() {
        // 1 h grid over the 1-day window (24 points), now on a grid edge.
        val now = 3_600_000L
        val firstStart = now - 86_400
        val frame = IntradayFrame(3600, 1)
        val refined = listOf(
            3_516_000L to 10.0, // window 0
            3_523_200L to 11.0, // window 2
            3_527_200L to 12.0, // window 3, then held flat
        )

        val out = flattenIntraday(refined, emptyList(), null, now, frame)
            ?: error("flatten failed")

        assertEquals(24, out.points.size)
        assertEquals(firstStart, out.points.first().first)
        assertEquals(10.0, out.points[0].second, 1e-9)
        assertEquals(10.0, out.points[1].second, 1e-9) // same price, next window
        assertEquals(11.0, out.points[2].second, 1e-9)
        assertEquals(12.0, out.points[3].second, 1e-9)
        assertEquals(12.0, out.points[23].second, 1e-9) // held to the latest window
        assertEquals(0, out.firstRealIndex)
    }

    @Test
    fun flattenIntradayFallsBackToDailyThenLivePin() {
        val now = 3_600_000L // day 41 of the epoch
        val frame = IntradayFrame(3600, 1)
        // Day 40 closes at 5.0; the (partial) day-41 cache says 6.0, live is 7.5.
        val daily = listOf(40L to 5.0, 41L to 6.0)

        val out = flattenIntraday(emptyList(), daily, 7.5, now, frame)
            ?: error("flatten failed")

        assertEquals(5.0, out.points[0].second, 1e-9) // day 40 -> daily close
        // window 8 is the first window of day 41 -> the LIVE pin
        assertEquals(7.5, out.points[8].second, 1e-9)
        assertEquals(7.5, out.points[23].second, 1e-9)
        assertEquals(0, out.firstRealIndex) // real closes, then the live price
    }

    @Test
    fun aDailyCloseIsNoEstimateInTheIntradayFrames() {
        val now = 10 * 86_400L + 3_600L   // day 10, 01:00
        val frame = IntradayFrame(6 * 3600, 5)
        fun firstReal(vararg closes: Long) = flattenIntraday(emptyList(), closes.map { it to 5.0 }, 7.5, now, frame)!!
        // A fund never has candles: closes through the window, a weekend between them.
        assertEquals(0, firstReal(4, 5, 8, 9).firstRealIndex)
        // Listed on day 8: before it only the first price is known.
        val listed = firstReal(8, 9)
        assertTrue(windowKeyOf(listed.points[listed.firstRealIndex].first).startsWith("1970-01-09"))
        // The last close is weeks old: only today's live price is real.
        val stale = flattenIntraday(emptyList(), listOf(-20L to 5.0), 7.5, now, frame)!!
        assertTrue(windowKeyOf(stale.points[stale.firstRealIndex].first).startsWith("1970-01-11"))
    }

    @Test
    fun flattenIntradayReturnsNullWithoutAnyPriceSource() {
        assertNull(flattenIntraday(emptyList(), emptyList(), null, 3_600_000L, IntradayFrame(3600, 1)))
    }

    @Test
    fun historicalWindowStateValuesRunningPositionsPerWindow() {
        val k0 = "1970-01-02 06:00"
        val k1 = "1970-01-02 12:00"
        val wallet = mapOf(
            "EUR" to listOf(
                WalletWindow(k0, 2.0, 0.5),
            ),
        )
        val pricing = mapOf(
            "EUR" to IntradayPricing(
                points = listOf(
                    108_000L to 10.0, // 1970-01-02 06:00
                    129_600L to 12.0, // 1970-01-02 12:00
                ),
                firstRealIndex = 1, // only window 1 is "real"
            ),
        )
        val spent = listOf(ChartPoint(k0, 5.0), ChartPoint(k1, 3.0))

        val series = historicalWindowState(spent, wallet, pricing)

        assertEquals(listOf(k0, k1), series.value.map { it.key })
        assertEquals(20.0, series.value[0].value, 1e-9) // 2.0 * 10
        assertEquals(24.0, series.value[1].value, 1e-9) // 2.0 * 12
        assertEquals(15.0, series.pl[0].value, 1e-9)   // 20 - 5
        assertEquals(16.0, series.pl[1].value, 1e-9)   // 24 - (5+3)
        assertEquals(5.0, series.bonus[0].value, 1e-9)  // 0.5 * 10
        assertEquals(6.0, series.bonus[1].value, 1e-9)  // 0.5 * 12
        assertEquals(1, series.estimatedCount)           // only window 0 estimated
    }

    @Test
    fun aCoinBoughtMidWindowWithShallowIntradayDataStaysDashed() {
        // BTC real from slot 0; ETH bought at slot 2, its intraday data
        // starts at slot 3: slot 2 is priced from ETH's fallback.
        val ts = listOf(108_000L, 129_600L, 151_200L, 172_800L)
        val wallet = mapOf(
            "BTC" to listOf(WalletWindow(windowKeyOf(ts[0]), 1.0, 0.0)),
            "ETH" to listOf(WalletWindow(windowKeyOf(ts[2]), 2.0, 0.0)),
        )
        val pricing = mapOf(
            "BTC" to IntradayPricing(ts.map { it to 100.0 }, firstRealIndex = 0),
            "ETH" to IntradayPricing(ts.map { it to 10.0 }, firstRealIndex = 3),
        )
        assertEquals(3, historicalWindowState(emptyList(), wallet, pricing).estimatedCount)
    }

    @Test
    fun aDustCoinWithoutPricesDoesNotDashTheLine() {
        val ts = listOf(108_000L, 129_600L)
        val wallet = mapOf(
            "BTC" to listOf(WalletWindow(windowKeyOf(ts[0]), 1.0, 0.0)),
            "DUST" to listOf(WalletWindow(windowKeyOf(ts[0]), 0.05, 0.0)),
        )
        val pricing = mapOf(
            "BTC" to IntradayPricing(ts.map { it to 100.0 }, firstRealIndex = 0),
            "DUST" to IntradayPricing(ts.map { it to 10.0 }, firstRealIndex = 2),
        )
        assertEquals(0, historicalWindowState(emptyList(), wallet, pricing).estimatedCount)
    }

    @Test
    fun aCoinSoldWithinTheWindowStillDashesTheSlotsItWasHeld() {
        val ts = listOf(108_000L, 129_600L, 151_200L)
        val wallet = mapOf(
            "BTC" to listOf(WalletWindow(windowKeyOf(ts[0]), 1.0, 0.0)),
            "ETH" to listOf(WalletWindow(windowKeyOf(ts[0]), 2.0, 0.0), WalletWindow(windowKeyOf(ts[2]), 0.0, 0.0)),
        )
        val pricing = mapOf(
            "BTC" to IntradayPricing(ts.map { it to 100.0 }, firstRealIndex = 0),
            "ETH" to IntradayPricing(ts.map { it to 10.0 }, firstRealIndex = 2),
        )
        assertEquals(2, historicalWindowState(emptyList(), wallet, pricing).estimatedCount)
    }

    @Test
    fun alignOverlayProjectsSeriesOntoTheirUnionGrid() {
        // The overlay must not drift: two series with different active
        // buckets live on the union grid (flows fill 0, stocks carry).
        val spent = OverlaySeries(
            ChartSeries.SPENT,
            listOf(ChartPoint("2026-01-05", 10.0), ChartPoint("2026-01-19", 5.0)),
            estimated = 0,
            flow = true,
        )
        val value = OverlaySeries(
            ChartSeries.VALUE,
            listOf(ChartPoint("2026-01-01", 100.0), ChartPoint("2026-01-12", 200.0)),
            estimated = 1, // 2026-01-01 is estimated, 2026-01-12 is real
        )

        val (grid, aligned) = alignOverlay(listOf(spent, value))

        assertEquals(
            listOf("2026-01-01", "2026-01-05", "2026-01-12", "2026-01-19"),
            grid,
        )
        val spentAligned = aligned.first { it.series == ChartSeries.SPENT }
        val valueAligned = aligned.first { it.series == ChartSeries.VALUE }
        // A bucket without a payment is 0, never the last payment again.
        assertEquals(listOf(0.0, 10.0, 0.0, 5.0), spentAligned.values)
        assertEquals(listOf(100.0, 100.0, 200.0, 200.0), valueAligned.values) // stock carry
        assertEquals(0, spentAligned.estimated)
        // everything before the first REAL key (01-12) is estimated:
        assertEquals(2, valueAligned.estimated)
    }

    @Test
    fun alignOverlayKeepsFullyEstimatedPrefixDashed() {
        val allReal = OverlaySeries(
            ChartSeries.VALUE,
            listOf(ChartPoint("a", 1.0), ChartPoint("b", 2.0)),
            estimated = 2, // both points estimated
        )
        val (_, aligned) = alignOverlay(listOf(allReal))
        assertEquals(2, aligned.first().estimated)

        val none = alignOverlay(emptyList())
        assertTrue(none.first.isEmpty())
    }

    // --------------------------------------------------------------------
    // The intraday frames end at NOW - the full window grid.

    @Test
    fun intradayGridStartFloorsToTheFrameGrid() {
        val now = 1_700_000_401L
        // 6h frame (21600 s slots, 30 d window):
        val s6 = intradayGridStart(now, TimeFrame.HOURS_6.intradayFrame!!)
        assertEquals(1_697_392_800L, s6) // 30 d back, floored to the 6h grid
        assertEquals(0L, s6 % 21_600L)
        // 15m frame (900 s slots, 7 d window):
        val s15 = intradayGridStart(now, TimeFrame.MINUTES_15.intradayFrame!!)
        assertEquals(1_699_395_300L, s15)
        assertEquals(0L, s15 % 900L)
        // an already-aligned "now": the window start stays on the grid
        assertEquals(21_600L, intradayGridStart(21_600L + 30L * 86_400L, TimeFrame.HOURS_6.intradayFrame!!))
    }

    // --------------------------------------------------------------------
    // The visible window: the frame span narrowed by the active range.

    @Test
    fun intradayWindowWithoutRangeIsTheFrameSpan() {
        val now = 1_700_000_401L
        val frame = TimeFrame.HOURS_6.intradayFrame!!
        assertEquals(
            intradayGridStart(now, frame)..now,
            intradayWindow(now, frame, null, null),
        )
    }

    @Test
    fun intradayWindowWiderThanTheFrameKeepsTheFrameSpan() {
        val now = 1_700_000_401L
        val frame = TimeFrame.HOURS_6.intradayFrame!! // 30 d
        val today = LocalDate.fromEpochDays(now / 86_400L)
        // Every preset is wider than any frame span: the intersection is
        // a no-op (the presets keep the default window untouched).
        assertEquals(
            intradayGridStart(now, frame)..now,
            intradayWindow(now, frame, today.minusYears(2), today),
        )
    }

    @Test
    fun theUiOrdersRunFinestFirstAndValueFirst() {
        assertEquals(
            listOf(
                TimeFrame.MINUTES_15, TimeFrame.HOURS_6, TimeFrame.DAY, TimeFrame.WEEK,
                TimeFrame.MONTH, TimeFrame.QUARTER, TimeFrame.YEAR,
            ),
            TimeFrame.menuOrder,
        )
        assertEquals(TimeFrame.entries.toSet(), TimeFrame.menuOrder.toSet())
        assertEquals(ChartSeries.VALUE, ChartSeries.chipOrder.first())
        assertEquals(ChartSeries.entries.toSet(), ChartSeries.chipOrder.toSet())
    }

    @Test
    fun intradayWindowWidensToTheCachedDepth() {
        val now = 1_700_000_401L
        val frame = TimeFrame.MINUTES_15.intradayFrame!! // 7 d
        val today = LocalDate.fromEpochDays(now / 86_400L)
        val depth = now - 30L * 86_400L + 123L // off-grid: floored to the slot
        val floored = depth - depth % 900L
        // A range reaching past the cache stops at the cached depth...
        assertEquals(
            floored..now,
            intradayWindow(now, frame, today.minusMonths(3), today, depth),
        )
        // ...a range inside the cache starts at its own start...
        val rangeStart = today.minusDays(20)
        assertEquals(
            rangeStart.toEpochDays() * 86_400L..now,
            intradayWindow(now, frame, rangeStart, today, depth),
        )
        // ...and "All" (no range start) keeps the default span.
        assertEquals(
            intradayGridStart(now, frame)..now,
            intradayWindow(now, frame, null, null, depth),
        )
    }

    @Test
    fun intradayWindowNeverWidensPastAShallowCache() {
        val now = 1_700_000_401L
        val frame = TimeFrame.MINUTES_15.intradayFrame!!
        val today = LocalDate.fromEpochDays(now / 86_400L)
        // The cache starts inside the default span: the span is the floor.
        assertEquals(
            intradayGridStart(now, frame)..now,
            intradayWindow(now, frame, today.minusMonths(3), today, now - 86_400L),
        )
    }

    @Test
    fun intradayWindowNarrowsTheStartToTheRangeStart() {
        val now = 1_700_000_401L
        val frame = TimeFrame.HOURS_6.intradayFrame!!
        val today = LocalDate.fromEpochDays(now / 86_400L)
        val rangeStart = today.minusDays(20) // inside the 30 d span
        assertEquals(
            rangeStart.toEpochDays() * 86_400L..now,
            intradayWindow(now, frame, rangeStart, today),
        )
    }

    @Test
    fun intradayWindowNarrowsTheEndToThePastRangeEnd() {
        val now = 1_700_000_401L
        val frame = TimeFrame.HOURS_6.intradayFrame!!
        val today = LocalDate.fromEpochDays(now / 86_400L)
        val rangeEnd = today.minusDays(3)
        // The whole range-end day is shown: the bound is the NEXT day's
        // start (day starts lie on the slot grid).
        assertEquals(
            intradayGridStart(now, frame)..rangeEnd.toEpochDays() * 86_400L + 86_400L,
            intradayWindow(now, frame, null, rangeEnd),
        )
    }

    @Test
    fun intradayWindowEndTodayEndsAtNow() {
        val now = 1_700_000_401L
        val frame = TimeFrame.HOURS_6.intradayFrame!!
        val today = LocalDate.fromEpochDays(now / 86_400L)
        val rangeStart = today.minusDays(5)
        val win = intradayWindow(now, frame, rangeStart, today)
        assertEquals(rangeStart.toEpochDays() * 86_400L, win!!.first)
        assertEquals(now, win.last) // today's partial day ends at now
    }

    @Test
    fun intradayWindowEmptyWhenNoSlotSurvives() {
        val frame = TimeFrame.HOURS_6.intradayFrame!!
        val now = 86_400L // 1970-01-02 00:00 - right on the range day's start
        val range = LocalDate(1970, 1, 2)
        // start == end == now: no slot fits.
        assertNull(intradayWindow(now, frame, range, range))
        // A start after the end never yields a window (defensive; the
        // range dialog forbids it).
        assertNull(intradayWindow(now, frame, range.plusDays(1), range))
    }

    @Test
    fun flattenIntradayHonorsTheVisibleWindow() {
        // 1 h slots over 1970-01-02 (the shared grid); the visible window
        // is the middle 12 slots. The refinement starts at slot 10, so
        // the window opens with a 2-slot estimated prefix - window-
        // relative, not grid-relative.
        val now = 172_800L
        val frame = IntradayFrame(3600, 1)
        val refined = (10 until 24).map { grid(it) to (10.0 + it) }
        val out = flattenIntraday(
            refined,
            listOf(1L to 5.0), // daily close held flat (epoch day 1)
            null,
            now,
            frame,
            windowStart = grid(8),
            windowEnd = grid(20),
        )
            ?: error("flatten failed")

        assertEquals(12, out.points.size)
        assertEquals(grid(8), out.points.first().first)
        assertEquals(grid(19), out.points.last().first)
        assertEquals(5.0, out.points[0].second, 1e-9)  // daily held flat
        assertEquals(5.0, out.points[1].second, 1e-9)
        assertEquals(20.0, out.points[2].second, 1e-9) // real from slot 10 on
        assertEquals(29.0, out.points[11].second, 1e-9)
        assertEquals(0, out.firstRealIndex) // the daily close before it is real too
    }

    @Test
    fun pastWindowEndsAtTheLastWindowPriceWithoutTheLivePin() {
        // The range END lies in the past: no slot ends on today, so the
        // daily-held-flat branch prices every window slot (the live pin
        // never fires) and the P/L stays inception-referenced - the
        // pre-window spend still opens the reference.
        val frame = IntradayFrame(3600, 1)
        val now = 172_800L // 1970-01-03 00:00 - the window covers day 2 only
        val out = flattenIntraday(
            emptyList(),
            listOf(1L to 5.0, 2L to 6.0), // day-2 close exists but is never shown
            99.0, // the live price must NOT appear
            now,
            frame,
            windowStart = 86_400L, // 1970-01-02 00:00
            windowEnd = 172_800L,  // exclusive: the whole past day
        )
            ?: error("flatten failed")
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val pricing = mapOf("BTC" to out)
        val spent = listOf(
            ChartPoint("1970-01-01 12:00", 7.0),  // pre-window (inception)
            ChartPoint("1970-01-02 05:00", 10.0), // in-window, slot 5
        )

        val series = historicalWindowState(spent, wallet, pricing)

        assertEquals(gridKeys(24), series.value.map { it.key })
        assertTrue(series.value.all { it.value == 10.0 }) // 2.0 x 5.0, no 99.0
        assertEquals(0, series.estimatedCount) // a real daily close, held flat
        assertEquals(3.0, series.pl[0].value, 1e-9) // 10 - 7 (inception opens it)
        assertEquals(-7.0, series.pl[5].value, 1e-9) // 10 - (7 + 10)
        assertEquals(-7.0, series.pl[23].value, 1e-9)
    }

    /** 24 one-hour slots of 1970-01-02 (the shared test grid).
     *  (86_400 = the epoch second of 1970-01-02 00:00 UTC.) */
    private fun grid(i: Int) = 86_400L + i * 3_600L

    private fun gridKeys(n: Int) = (0 until n).map {
        "1970-01-02 ${it.toString().padStart(2, '0')}:00"
    }

    @Test
    fun historicalWindowStateStaleOpeningLineOnlyRidesTheFullGrid() {
        // Stale export: the core emits ONLY the opening line (the position
        // held at the window start), no in-window change. With refinement
        // (real candles across the whole window):
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val refined = (0 until 24).map { grid(it) to (10.0 + it * 0.5) }
        val pricing = mapOf("BTC" to IntradayPricing(refined, 0))

        val series = historicalWindowState(emptyList(), wallet, pricing)

        assertEquals(gridKeys(24), series.value.map { it.key })
        assertEquals(20.0, series.value[0].value, 1e-9)   // 2.0 x 10.0
        assertEquals(2 * (10.0 + 11 * 0.5), series.value[11].value, 1e-9)
        assertEquals(2 * (10.0 + 23 * 0.5), series.value[23].value, 1e-9) // last slot = live-pin value
        assertEquals(0, series.estimatedCount) // refined across the whole window
        assertEquals(0.0, series.bonus.last().value, 1e-9)
    }

    @Test
    fun historicalWindowStateStaleWithoutRefinementIsFullyEstimated() {
        // Same stale export, refinement unavailable (429 wall / offline):
        // daily-held-flat pricing -> the whole line is the estimated style.
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val flat = (0 until 24).map { grid(it) to 10.0 }
        val pricing = mapOf("BTC" to IntradayPricing(flat, 24)) // nothing "real"

        val series = historicalWindowState(emptyList(), wallet, pricing)

        assertEquals(gridKeys(24), series.value.map { it.key })
        assertEquals(24, series.value.size.toLong())
        assertTrue(series.value.all { it.value == 20.0 })
        assertEquals(24, series.estimatedCount) // degraded mode, one pass
    }

    @Test
    fun historicalWindowStateCarriesPositionOverQuietSlots() {
        // Partial overlap: opening line (2.0) + one in-window change at
        // slot 5 (-0.5 -> 1.5); spent flow lands on the FULL grid at its
        // own slot and stays cumulative.
        val wallet = mapOf(
            "BTC" to listOf(
                WalletWindow("1970-01-02 00:00", 2.0, 0.0),
                WalletWindow("1970-01-02 05:00", 1.5, 0.0),
            ),
        )
        val flat = (0 until 24).map { grid(it) to 10.0 }
        val pricing = mapOf("BTC" to IntradayPricing(flat, 0))
        val spent = listOf(ChartPoint("1970-01-02 05:00", 10.0))

        val series = historicalWindowState(spent, wallet, pricing)

        assertEquals(gridKeys(24), series.value.map { it.key })
        assertEquals(20.0, series.value[4].value, 1e-9) // carried: 2.0 x 10 before slot 5
        assertEquals(15.0, series.value[5].value, 1e-9) // changed at slot 5
        assertEquals(15.0, series.value[23].value, 1e-9) // carried again after
        assertEquals(20.0, series.pl[4].value, 1e-9) // spent lands at its slot
        assertEquals(5.0, series.pl[5].value, 1e-9) // 15 - 10
        assertEquals(5.0, series.pl[23].value, 1e-9) // cumulative flow stays deducted
    }

    @Test
    fun historicalWindowStateFreshExportCreatesAndClosesMidWindow() {
        // Fresh export: nothing held at the window start (NO opening line),
        // one purchase at slot 3, one sale at slot 10 - regression-equivalent
        // to the old union-grid values, now on the full window grid.
        val wallet = mapOf(
            "BTC" to listOf(
                WalletWindow("1970-01-02 03:00", 1.0, 0.2),
                WalletWindow("1970-01-02 10:00", 0.0, 0.0),
            ),
        )
        val flat = (0 until 24).map { grid(it) to 10.0 }
        val pricing = mapOf("BTC" to IntradayPricing(flat, 0))

        val series = historicalWindowState(emptyList(), wallet, pricing)

        assertEquals(gridKeys(24), series.value.map { it.key })
        assertEquals(0.0, series.value[0].value, 1e-9) // no rows before creation
        assertEquals(0.0, series.value[2].value, 1e-9)
        assertEquals(10.0, series.value[3].value, 1e-9) // 1.0 x 10 from slot 3
        assertEquals(2.0, series.bonus[3].value, 1e-9) // 0.2 x 10
        assertEquals(10.0, series.value[9].value, 1e-9)
        assertEquals(0.0, series.value[10].value, 1e-9) // closed: carry holds 0
        assertEquals(0.0, series.value[23].value, 1e-9)
        assertEquals(0.0, series.bonus[10].value, 1e-9)
    }

    @Test
    fun historicalWindowStateWithoutPricingIsEmpty() {
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val series = historicalWindowState(emptyList(), wallet, emptyMap())
        assertTrue(series.value.isEmpty())
        assertTrue(series.pl.isEmpty())
        assertTrue(series.bonus.isEmpty())
    }

    @Test
    fun historicalWindowStatePlStartsFromPreWindowSpend() {
        // The input is the FULL-LEDGER flow (the frame's fetch runs with
        // fromEpoch = 0): the 7.0 spent on 1970-01-01 precedes the grid
        // and must open the P/L reference - the line differs from the
        // value line by the ALL-TIME total, not just the in-window one.
        val flat = (0 until 24).map { grid(it) to 10.0 }
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val pricing = mapOf("BTC" to IntradayPricing(flat, 0))
        val spent = listOf(
            ChartPoint("1970-01-01 12:00", 7.0),  // pre-window
            ChartPoint("1970-01-02 05:00", 10.0), // in-window, slot 5
        )

        val series = historicalWindowState(spent, wallet, pricing)

        assertEquals(20.0, series.value[0].value, 1e-9)
        assertEquals(13.0, series.pl[0].value, 1e-9)      // 20 - 7 (pre-window opens it)
        assertEquals(13.0, series.pl[4].value, 1e-9)
        assertEquals(3.0, series.pl[5].value, 1e-9)        // 20 - (7 + 10)
        assertEquals(20.0 - 17.0, series.pl[23].value, 1e-9) // last slot = value - all-time
    }

    @Test
    fun historicalWindowStateNoPreWindowSpendMatchesTheWindowedTotal() {
        // Regression guard: with no flow before the grid, the inception
        // total equals the old windowed total (the pre-fix output).
        val flat = (0 until 24).map { grid(it) to 10.0 }
        val wallet = mapOf("BTC" to listOf(WalletWindow("1970-01-02 00:00", 2.0, 0.0)))
        val pricing = mapOf("BTC" to IntradayPricing(flat, 0))
        val spent = listOf(ChartPoint("1970-01-02 05:00", 10.0))

        val series = historicalWindowState(spent, wallet, pricing)

        assertEquals(20.0, series.pl[4].value, 1e-9) // no flow before slot 5
        assertEquals(10.0, series.pl[5].value, 1e-9) // 20 - 10
        assertEquals(10.0, series.pl[23].value, 1e-9) // cumulative stays deducted
    }

    @Test
    fun windowedSpentFlowKeepsOnlyTheFrameWindow() {
        val gridStart = 86_400L // 1970-01-02 00:00
        val spent = listOf(
            ChartPoint("1970-01-01 12:00", 7.0),  // pre-window -> dropped
            ChartPoint("1970-01-02 00:00", 4.0),  // boundary slot -> kept
            ChartPoint("1970-01-02 18:00", 6.0),
        )

        val windowed = windowedSpentFlow(spent, gridStart)

        assertEquals(
            listOf("1970-01-02 00:00", "1970-01-02 18:00"),
            windowed.map { it.key },
        )
        assertTrue(windowedSpentFlow(listOf(ChartPoint("1970-01-01 12:00", 7.0)), gridStart).isEmpty())
        assertTrue(windowedSpentFlow(emptyList(), gridStart).isEmpty())
    }

    @Test
    fun windowedSpentFlowWithoutInWindowSpendIsAFlatZeroLine() {
        val gridStart = 86_400L // 1970-01-02 00:00
        val windowEnd = gridStart + 86_400L + 300L // mid-slot "now" on day 3
        val pre = listOf(ChartPoint("1970-01-01 12:00", 7.0))
        val line = windowedSpentFlow(pre, gridStart, windowEnd, 900L)
        assertEquals("1970-01-02 00:00", line.first().key)
        assertEquals("1970-01-03 00:00", line.last().key)
        assertTrue(line.all { it.value == 0.0 })
        // A window shorter than one slot has no line to draw.
        assertTrue(windowedSpentFlow(pre, gridStart, gridStart + 100L, 900L).size < 2)
    }

    // --------------------------------------------------------------------
    // The cumulative "Ausgaben" view (running total from the export's start).

    @Test
    fun cumulativePrefixSumsKeepTheKeys() {
        val flow = listOf(
            ChartPoint("2026-01", 10.0),
            ChartPoint("2026-02", -5.0),
            ChartPoint("2026-03", 7.0),
        )
        val cum = cumulative(flow)
        assertEquals(listOf("2026-01", "2026-02", "2026-03"), cum.map { it.key })
        assertEquals(10.0, cum[0].value, 1e-9)
        assertEquals(5.0, cum[1].value, 1e-9)   // 10 - 5
        assertEquals(12.0, cum[2].value, 1e-9)   // 10 - 5 + 7
    }

    @Test
    fun cumulativeSinglePointAndEmpty() {
        assertEquals(
            listOf(ChartPoint("k", 3.0)),
            cumulative(listOf(ChartPoint("k", 3.0))),
        )
        assertTrue(cumulative(emptyList()).isEmpty())
    }

    @Test
    fun cumulativeOverDailyBucketsTelescopesToTheTotalSpent() {
        val daily = listOf(
            DailyPoint(day(2026, 1, 5), 100.0),
            DailyPoint(day(2026, 1, 6), 50.0),
            DailyPoint(day(2026, 2, 3), 25.0),
            DailyPoint(day(2026, 2, 4), 25.0),
        )
        val cum = cumulative(bucketize(daily, TimeFrame.MONTH, isFlow = true))
        assertEquals(listOf("2026-01", "2026-02"), cum.map { it.key })
        assertEquals(150.0, cum[0].value, 1e-9)
        assertEquals(200.0, cum[1].value, 1e-9)   // == the fixture total
        assertEquals(200.0, daily.sumOf { it.value }, 1e-9)
    }

    @Test
    fun cumulativeDailyWindowStillCarriesPreWindowSpend() {
        // Reference = the export's start, NOT the visible window: the first
        // visible bucket keeps all pre-window spend.
        val daily = listOf(
            DailyPoint(day(2025, 11, 3), 60.0),
            DailyPoint(day(2025, 12, 1), 40.0),
            DailyPoint(day(2026, 1, 10), 10.0),
            DailyPoint(day(2026, 1, 20), 5.0),
            DailyPoint(day(2026, 2, 15), 1.0),
        )
        val cum = cumulative(bucketize(daily, TimeFrame.MONTH, isFlow = true))
        val (visible, _) = limitRange(cum, 0, TimeFrame.MONTH, day(2026, 1, 1), null)
        assertEquals(listOf("2026-01", "2026-02"), visible.map { it.key })
        assertEquals(115.0, visible[0].value, 1e-9)  // pre-window 100 carried
        assertEquals(116.0, visible[1].value, 1e-9)
    }

    @Test
    fun intradaySpentCumulativeCarriesPreWindowSpendOntoTheGrid() {
        // Full-LEDGER rows (fromEpoch = 0): two pre-window slots, then the
        // window. The dense grid carries 30 from the window start.
        val frame = IntradayFrame(3600, 1)   // 1-h slots, 1-d window
        val now = 172_800L                   // grid = 1970-01-02 00:00..23:00
        val rows = listOf(
            ChartPoint("1970-01-01 20:00", 20.0),  // pre-window
            ChartPoint("1970-01-01 22:00", 10.0),  // pre-window
            ChartPoint("1970-01-02 02:00", 5.0),   // grid(2)
            ChartPoint("1970-01-02 05:00", 1.0),   // grid(5)
        )
        val cum = intradaySpentCumulative(rows, now, frame)
        assertEquals(gridKeys(24), cum.map { it.key })
        assertEquals(30.0, cum[0].value, 1e-9)      // pre-window carry
        assertEquals(30.0, cum[1].value, 1e-9)      // quiet slot carries
        assertEquals(35.0, cum[2].value, 1e-9)      // +5 at slot 2
        assertEquals(35.0, cum[4].value, 1e-9)      // carried across the gap
        assertEquals(36.0, cum[5].value, 1e-9)      // +1 at slot 5
        assertEquals(36.0, cum[23].value, 1e-9)     // carried to the end
        assertEquals(36.0, rows.sumOf { it.value }, 1e-9)  // last == total
    }

    @Test
    fun intradaySpentCumulativeHonorsTheVisibleWindow() {
        // Full-LEDGER rows over the 1970-01-02 grid; the visible window
        // is slots 8..19. Pre-window spend carries into the first
        // visible slot; a row after the window end is dropped.
        val frame = IntradayFrame(3600, 1)
        val now = 172_800L
        val rows = listOf(
            ChartPoint("1970-01-01 20:00", 20.0), // pre-window
            ChartPoint("1970-01-02 09:00", 5.0),  // slot 9
            ChartPoint("1970-01-02 13:00", 1.0),  // slot 13
            ChartPoint("1970-01-02 21:00", 3.0),  // slot 21 - after the window
        )
        val cum = intradaySpentCumulative(rows, now, frame, windowStart = grid(8), windowEnd = grid(20))

        assertEquals(12, cum.size)
        assertEquals("1970-01-02 08:00", cum[0].key)
        assertEquals(20.0, cum[0].value, 1e-9) // pre-window carry
        assertEquals(25.0, cum[1].value, 1e-9) // +5 at slot 9
        assertEquals(26.0, cum[5].value, 1e-9) // +1 at slot 13
        assertEquals(26.0, cum[11].value, 1e-9) // the slot-21 row is after the window
    }

    @Test
    fun intradaySpentCumulativeAllPreWindowIsAFlatLine() {
        // Nothing spent inside the window: the accumulated level, flat.
        val frame = IntradayFrame(3600, 1)
        val now = 172_800L
        val cum = intradaySpentCumulative(
            listOf(ChartPoint("1970-01-01 12:00", 42.0)),
            now,
            frame,
        )
        assertEquals(gridKeys(24), cum.map { it.key })
        assertTrue(cum.all { it.value == 42.0 })
    }

    @Test
    fun intradaySpentCumulativeEmptyRowsIsEmpty() {
        val frame = IntradayFrame(3600, 1)
        val now = 172_800L
        assertTrue(intradaySpentCumulative(emptyList(), now, frame).isEmpty())
    }

    // ----------------------------------------------------------------
    // Per-wallet series (the wallet scope's single line)
    // ----------------------------------------------------------------

    @Test
    fun `wallet line keeps only its own currency across buckets`() {
        // Two wallets, one history: the BTC line is exactly BTC's
        // contribution; ETH (arriving in March) must not leak in.
        val wallet =
            mapOf(
                "BTC" to listOf(
                    WalletDay(day(2023, 1, 5), 1.0, 0.0),
                    WalletDay(day(2023, 6, 10), 0.5, 0.0),
                ),
                "ETH" to listOf(WalletDay(day(2023, 3, 1), 2.0, 2.0)),
            )
        val prices =
            mapOf(
                "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 20000.0, ed(2023, 6, 1) to 30000.0)),
                "ETH" to PriceSeries(listOf(ed(2023, 3, 1) to 100.0)),
            )
        val (value, pl, bonus, estimatedCount) = walletValueSeries(
            wallet, prices, "BTC", TimeFrame.MONTH, day(2023, 7, 15),
            currentPrices = mapOf("BTC" to 30000.0, "ETH" to 120.0),
        )!!
        assertEquals(
            listOf("2023-01", "2023-02", "2023-03", "2023-04", "2023-05", "2023-06", "2023-07"),
            value.map { it.key },
        )
        assertEquals(20000.0, value[0].value, 1e-6)
        assertEquals(20000.0, value[2].value, 1e-6)   // no ETH in March
        assertEquals(15000.0, value[5].value, 1e-6) // 0.5 x 30000
        assertEquals(0.5 * 30000.0, value[6].value, 1e-6)  // live pin, BTC only
        // No spent flow is passed for a single wallet: P/L == value, and
        // the bonus line is BTC-only (0 here) as well.
        assertEquals(value.map { it.value }, pl.map { it.value })
        assertEquals(0.0, bonus[6].value, 1e-9)
        assertEquals(0, estimatedCount)   // BTC has real history from day one
    }

    @Test
    fun `wallet estimated region follows its own history start`() {
        // BTC since January with history only from June; ETH history
        // starts in mid-July (AFTER most of the domain). The BTC wallet
        // line must dash only Jan..May (its OWN start) - the aggregate's
        // all-symbols start would push the prefix to June.
        val wallet =
            mapOf(
                "BTC" to (1..7).map { WalletDay(day(2023, it, 2), 1.0, 0.0) },
                "ETH" to listOf(WalletDay(day(2023, 1, 2), 10.0, 0.0)),
            )
        val prices =
            mapOf(
                "BTC" to PriceSeries(listOf(ed(2023, 6, 1) to 20000.0, ed(2023, 7, 1) to 25000.0)),
                "ETH" to PriceSeries(listOf(ed(2023, 7, 15) to 100.0)),
            )
        val (value, _, _, estimatedCount) = walletValueSeries(
            wallet, prices, "BTC", TimeFrame.MONTH, day(2023, 7, 15),
        )!!
        assertEquals(7, value.size)
        assertEquals(5, estimatedCount)   // Jan..May, BTC's own start only
        // June: 1.0 x 20000 (the June-1 point); July (open, no live
        // price): back-filled on the July-1 point.
        assertEquals(20000.0, value[5].value, 1e-6)
        assertEquals(25000.0, value[6].value, 1e-6)
    }

    @Test
    fun `wallet without any history stays zero and fully estimated except the pin`() {
        val wallet = mapOf("DOGE" to listOf(WalletDay(day(2023, 1, 2), 100.0, 0.0)))
        val (value, _, _, estimatedCount) = walletValueSeries(
            wallet, emptyMap(), "DOGE", TimeFrame.MONTH, day(2023, 3, 10),
        )!!
        assertEquals(3, value.size)   // Jan..Mar
        value.forEach { assertEquals(0.0, it.value, 1e-12) }
        assertEquals(2, estimatedCount)   // only the open (pinned) bucket is real
    }

    @Test
    fun `wallet with a single active day yields one bucket`() {
        // 2023-05-11 is a Thursday: the single (open, live-pinned) bucket
        // is exactly that day's ISO week.
        val wallet = mapOf("BTC" to listOf(WalletDay(day(2023, 5, 11), 2.0, 0.5)))
        val prices = mapOf("BTC" to PriceSeries(listOf(ed(2023, 5, 1) to 20000.0)))
        val (value, pl, bonus, estimatedCount) = walletValueSeries(
            wallet, prices, "BTC", TimeFrame.WEEK, day(2023, 5, 11),
        )!!
        assertEquals(1, value.size)
        assertEquals("2023-W19", value[0].key)
        assertEquals(40000.0, value[0].value, 1e-9)
        assertEquals(40000.0, pl[0].value, 1e-9)   // no spent flow -> P/L == value
        assertEquals(10000.0, bonus[0].value, 1e-9)
        assertEquals(0, estimatedCount)   // the single bucket IS the pinned one
    }

    @Test
    fun `wallet line is null for a wallet without activity`() {
        val wallet = mapOf("ETH" to listOf(WalletDay(day(2023, 1, 5), 1.0, 0.0)))
        val prices = mapOf("ETH" to PriceSeries(listOf(ed(2023, 1, 1) to 100.0)))
        assertNull(walletValueSeries(wallet, prices, "BTC", TimeFrame.MONTH, day(2023, 1, 20)))
        val emptyWallet = mapOf("BTC" to listOf<WalletDay>())
        assertNull(walletValueSeries(emptyWallet, prices, "BTC", TimeFrame.MONTH, day(2023, 1, 20)))
    }

    @Test
    fun `wallet lines sum to the aggregate value without spent`() {
        // Cross-check of the reuse: with no spent flow the aggregate's
        // value line is the bucket-wise sum of the wallet lines (a bucket
        // before a wallet's first day counts only the wallets already
        // active).
        val wallet =
            mapOf(
                "BTC" to listOf(
                    WalletDay(day(2023, 1, 5), 1.0, 0.0),
                    WalletDay(day(2023, 6, 10), 0.5, 0.0),
                ),
                "ETH" to listOf(WalletDay(day(2023, 3, 1), 2.0, 0.0)),
            )
        val prices =
            mapOf(
                "BTC" to PriceSeries(listOf(ed(2023, 1, 1) to 20000.0)),
                "ETH" to PriceSeries(listOf(ed(2023, 3, 1) to 100.0)),
            )
        val (aggregate, _, _) = historicalStockSeries(
            wallet, prices, emptyList(), TimeFrame.MONTH, day(2023, 7, 15),
        )
        val btc = walletValueSeries(wallet, prices, "BTC", TimeFrame.MONTH, day(2023, 7, 15))!!
            .value.associate { it.key to it.value }
        val eth = walletValueSeries(wallet, prices, "ETH", TimeFrame.MONTH, day(2023, 7, 15))!!
            .value.associate { it.key to it.value }
        assertEquals(7, aggregate.size)
        assertEquals(7, btc.size)
        assertEquals(5, eth.size)   // ETH's own line starts in March
        for (bucket in aggregate) {
            val sum = (btc[bucket.key] ?: 0.0) + (eth[bucket.key] ?: 0.0)
            assertEquals(bucket.value, sum, 1e-6)
        }
    }

    @Test
    fun `intraday wallet line follows the single currency`() {
        // 14 one-hour slots (00:00..11:00 of 1970-01-02): BTC carries 2.0
        // into the window and drops to 1.5 at slot 5; the refined price
        // rises 0.5 per slot. The ETH row must not touch the BTC line.
        val rows =
            listOf(
                "BTC;1970-01-02 00:00;2.0;0.0",
                "BTC;1970-01-02 05:00;1.5;0.0",
                "ETH;1970-01-02 00:00;3.0;0.0",
            )
        val refined = (0 until 24).map { grid(it) to (10.0 + it * 0.5) }
        val series = walletIntradayValueSeries(
            subWalletRows = rows,
            intraday = mapOf("BTC" to refined, "ETH" to refined),
            daily = emptyMap(),
            cur = "BTC",
            livePrices = emptyMap(),
            nowTsSec = 136_800L,   // 1970-01-02 12:00 UTC
            frame = IntradayFrame(3_600, 7),
            windowStart = 86_400L,
            windowEnd = 136_800L,
        )
        assertNotNull(series)
        val (value, _, _, estimatedCount) = series!!
        assertEquals(gridKeys(14), value.map { it.key })
        assertEquals(20.0, value[0].value, 1e-9)   // 2.0 x 10.0 - no ETH leak
        assertEquals(24.0, value[4].value, 1e-9)   // 2.0 x 12.0
        assertEquals(18.75, value[5].value, 1e-9) // 1.5 x 12.5 (balance change)
        assertEquals(1.5 * (10.0 + 13 * 0.5), value[13].value, 1e-9)
        assertEquals(0, estimatedCount)   // refined across the whole window
    }

    @Test
    fun `intraday wallet line without refinement rides the daily close`() {
        // Daily-only pricing (429 wall / offline): the daily close is held
        // flat; it is a real price, so the line is no estimate.
        val rows = listOf("BTC;1970-01-02 00:00;2.0;0.0")
        val series = walletIntradayValueSeries(
            subWalletRows = rows,
            intraday = emptyMap(),
            daily = mapOf("BTC" to listOf(0L to 10.0)),
            cur = "BTC",
            livePrices = emptyMap(),
            nowTsSec = 259_200L,    // 1970-01-03 12:00 UTC
            frame = IntradayFrame(3_600, 7),
            windowStart = 172_800L, // 1970-01-03 00:00 UTC
            windowEnd = 259_200L,
        )
        assertNotNull(series)
        val (value, _, _, estimatedCount) = series!!
        assertEquals(24, value.size)
        value.forEach { assertEquals(20.0, it.value, 1e-9) }
        assertEquals(0, estimatedCount)
    }

    @Test
    fun `intraday wallet line is null without the currency rows`() {
        val rows = listOf("BTC;1970-01-02 00:00;2.0;0.0")
        assertNull(
            walletIntradayValueSeries(
                subWalletRows = rows,
                intraday = emptyMap(),
                daily = emptyMap(),
                cur = "ETH",
                livePrices = emptyMap(),
                nowTsSec = 136_800L,
                frame = IntradayFrame(3_600, 7),
                windowStart = 86_400L,
                windowEnd = 136_800L,
            ),
        )
    }

    @Test
    fun theStoredIntervalIsRestored() {
        assertEquals(TimeFrame.MINUTES_15, timeFrameFromStored("MINUTES_15"))
        assertEquals(TimeFrame.QUARTER, timeFrameFromStored("QUARTER"))
    }

    @Test
    fun noOrUnknownStoredIntervalOpensOnDay() {
        assertEquals(TimeFrame.DAY, timeFrameFromStored(null))
        assertEquals(TimeFrame.DAY, timeFrameFromStored("FORTNIGHT"))
    }

    @Test
    fun compactEuroAxisLabels() {
        val en = "en"
        val de = "de"
        assertEquals("0 €", compactEuro(0.0, en))
        assertEquals("950 €", compactEuro(950.4, en))
        assertEquals("-300 €", compactEuro(-300.0, en))
        assertEquals("1k €", compactEuro(1_000.0, en))
        assertEquals("1.2k €", compactEuro(1_234.0, en))
        assertEquals("1,2k €", compactEuro(1_234.0, de))
        assertEquals("-2.5k €", compactEuro(-2_500.0, en))
        assertEquals("3M €", compactEuro(3_000_000.0, en))
        assertEquals("1,5M €", compactEuro(1_520_000.0, de))
    }

    @Test
    fun compactEuroPicksTheUnitAfterRounding() {
        val en = "en"
        assertEquals("1k €", compactEuro(999.6, en))
        assertEquals("999 €", compactEuro(999.4, en))
        assertEquals("1M €", compactEuro(999_960.0, en))
        assertEquals("-1M €", compactEuro(-999_960.0, en))
        assertEquals("999.9k €", compactEuro(999_940.0, en))
    }

    @Test
    fun `a coin with only a live price makes the days before today an estimate`() {
        val d1 = LocalDate(2026, 6, 1)
        fun day(d: LocalDate, balance: Double) = WalletDay(d, balance, 0.0)
        val series = historicalStockSeries(
            walletSeries = mapOf("AAA" to listOf(day(d1, 1.0)), "BBB" to listOf(day(d1, 100.0))),
            prices = mapOf("AAA" to PriceSeries(listOf(d1.toEpochDays() to 10.0))),
            spentPoints = listOf(DailyPoint(d1, 1010.0)),
            frame = TimeFrame.DAY,
            today = LocalDate(2026, 6, 4),
            currentPrices = mapOf("AAA" to 10.0, "BBB" to 37.0),
        )
        assertEquals(4, series.value.size)
        assertEquals(3, series.estimatedCount)
    }

    @Test
    fun aRefinementOfLastWeekDoesNotOverrideTheCloses() {
        val now = 20 * 86_400L + 3_600L // day 20, 01:00
        val frame = IntradayFrame(6 * 3600, 5)
        val refined = listOf(10 * 86_400L to 3.0) // the app was last open ten days ago
        val daily = (12L..19L).map { it to 5.0 }
        val out = flattenIntraday(refined, daily, 7.5, now, frame)!!
        assertEquals(5.0, out.points.first().second, 1e-9)
        assertEquals(7.5, out.points.last().second, 1e-9)
        assertEquals(0, out.firstRealIndex)
        // With nothing newer it is still the best guess - and drawn as one.
        val only = flattenIntraday(refined, emptyList(), null, now, frame)!!
        assertEquals(3.0, only.points.last().second, 1e-9)
        assertEquals(only.points.size, only.firstRealIndex)
        // A few hours without a candle stay refined.
        val fresh = flattenIntraday(listOf(now - 10 * 3600 to 6.0), daily, null, now, frame)!!
        assertEquals(6.0, fresh.points.last().second, 1e-9)
    }

    @Test
    fun flattenIntradayHoldsTheLastCloseOnPastDays() {
        // Closes end on day 40, now is day 43: days 41 and 42 are not worth today's price.
        val now = 43 * 86_400L + 7_200L
        val out = flattenIntraday(emptyList(), listOf(39L to 9.0, 40L to 10.0), 20.0, now, IntradayFrame(3600, 3)) ?: error("flatten failed")
        fun at(day: Long) = out.points.filter { it.first / 86_400L == day }.map { it.second }.distinct()
        assertEquals(listOf(10.0), at(41))
        assertEquals(listOf(10.0), at(42))
        assertEquals(listOf(20.0), at(43))
    }
}
