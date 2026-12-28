package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.SheetSource
import at.msd.friehs_bicha.cdcsvparser.ui.nav.HeroViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.nav.NetWorthViewModel
import at.msd.friehs_bicha.cdcsvparser.ui.nav.buildReturns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The net-worth and hero view models over a fake balance sheet (no core). */
@OptIn(ExperimentalCoroutinesApi::class)
class SheetViewModelsTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private class FakeSheet(
        var snapshot: List<String> = emptyList(),
        val lines: Map<String, List<String>> = emptyMap(),
    ) : SheetSource {
        var snapshotReads = 0
        /** So many of the next snapshot reads find the core busy. */
        var busyReads = 0
        override fun netWorthSnapshot(): List<String> {
            snapshotReads++
            if (busyReads > 0) {
                busyReads--
                throw CoreBusyException(IllegalStateException("test"))
            }
            return snapshot
        }
        override fun sheetLines(kind: String): List<String> = lines[kind].orEmpty()
        var metricReads = 0
        var fireReads = 0
        var flowReads = 0
        /** So many of the next reads of these three find the core busy. */
        var busyFigures = 0
        override fun returnMetrics(series: List<String>): List<String> = figure { metricReads++ }
        override fun fire(series: List<String>): List<String> = figure { fireReads++ }
        override fun flows(): List<String> = figure { flowReads++ }
        private fun figure(count: () -> Unit): List<String> {
            count()
            if (busyFigures-- > 0) throw CoreBusyException(IllegalStateException("test"))
            return emptyList()
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun netWorthReadsTheSnapshotAndJoinsGoalsWithTheirProgress() = runTest(dispatcher) {
        val sheet = FakeSheet(
            snapshot = listOf(
                "NW;1234.56;355000;104092.9792;252141.5808",
                "GP;u1;1234.56;1000;1.23456;reached",
            ),
            lines = mapOf(
                "G" to listOf("G;u1;Bike;1000;-;ASSETS"),
                "L" to listOf("L;l1;Loan;1000;0;2026-01-01;-;-;bal;800"),
            ),
        )
        val vm = NetWorthViewModel(sheet = sheet, io = dispatcher, wallets = { emptyList() })
        assertEquals(252141.5808, vm.snapshot!!.netWorthEur, 1e-6)
        assertEquals(1, vm.goalRows.size)
        assertEquals("Bike", vm.goalRows.single().label)
        assertTrue(vm.goalRows.single().reached)
        assertEquals(listOf("Loan" to 800.0), vm.sankeyInputs!!.liabilities)
    }

    @Test
    fun netWorthWithoutASnapshotLineStaysEmpty() = runTest(dispatcher) {
        val vm = NetWorthViewModel(sheet = FakeSheet(), io = dispatcher, wallets = { emptyList() })
        assertNull(vm.snapshot)
        assertTrue(vm.goalRows.isEmpty())
    }

    @Test
    fun netWorthReturnsAreClearedWithoutASeries() = runTest(dispatcher) {
        val vm = NetWorthViewModel(sheet = FakeSheet(), io = dispatcher, wallets = { emptyList() })
        vm.rebuildReturns(null, emptyMap())
        assertNull(vm.returns)
    }

    @Test
    fun heroReadsTheSnapshotLinesAndTheSignInSeam() = runTest(dispatcher) {
        val sheet = FakeSheet(snapshot = listOf("NW;10;0;0;10"))
        val vm = HeroViewModel(sheet = sheet, io = dispatcher, signedIn = { false })
        assertEquals(listOf("NW;10;0;0;10"), vm.sheetLines)
        assertFalse(vm.isSignedIn)
        vm.refreshSheetLines()
        assertEquals(2, sheet.snapshotReads)
        vm.rebuildSummary(emptyMap())
        assertNull("no chart series yet: no hero delta", vm.summary)
    }

    @Test
    fun heroShowsTheNetWorthOfAModelWithoutWallets() = runTest(dispatcher) {
        val bankOnly = ChartSeries(emptyList(), emptyList(), emptyList())
        val vm = HeroViewModel(
            sheet = FakeSheet(snapshot = listOf("NW;1500;0;0;1500")),
            io = dispatcher, signedIn = { false }, widgetSink = { _, _ -> }, monthSink = {},
        )
        vm.onChartSeries(bankOnly)
        vm.rebuildSummary(emptyMap())
        assertEquals(1500.0, vm.summary!!.headlineEur, 1e-9)

        val empty = HeroViewModel(
            sheet = FakeSheet(snapshot = listOf("NW;0;0;0;0")),
            io = dispatcher, signedIn = { false }, widgetSink = { _, _ -> }, monthSink = {},
        )
        empty.onChartSeries(bankOnly)
        empty.rebuildSummary(emptyMap())
        assertNull("nothing owned, nothing owed: no 0 EUR card", empty.summary)
    }

    @Test
    fun heroReadsAgainWhenTheCoreWasBusyAfterAPost() = runTest(dispatcher) {
        val sheet = FakeSheet(snapshot = listOf("NW;10;0;0;10"))
        val vm = HeroViewModel(
            sheet = sheet, io = dispatcher, signedIn = { false }, widgetSink = { _, _ -> }, monthSink = {},
        )
        sheet.snapshot = listOf("NW;20;0;0;20")
        sheet.busyReads = 2
        vm.onChartSeries(ChartSeries(emptyList(), emptyList()))
        advanceUntilIdle()
        assertEquals(listOf("NW;20;0;0;20"), vm.sheetLines)
        assertEquals("the first read, two busy ones, the answer", 4, sheet.snapshotReads)
    }

    @Test
    fun netWorthReadsAgainWhenTheCoreWasBusy() = runTest(dispatcher) {
        val sheet = FakeSheet(snapshot = listOf("NW;10;0;0;10"))
        val vm = NetWorthViewModel(sheet = sheet, io = dispatcher, wallets = { emptyList() })
        sheet.snapshot = listOf("NW;20;0;0;20")
        sheet.busyReads = 2
        vm.refreshSnapshot()
        advanceUntilIdle()
        assertEquals(20.0, vm.snapshot!!.netWorthEur, 1e-9)
    }

    @Test
    fun fireIsAskedAgainWhenTheCoreWasBusy() = runTest(dispatcher) {
        val sheet = FakeSheet()
        val vm = NetWorthViewModel(sheet = sheet, io = dispatcher, wallets = { emptyList() })
        val before = sheet.fireReads
        sheet.busyFigures = 2
        vm.refreshFire()
        advanceUntilIdle()
        assertEquals("two busy ones, the answer", before + 3, sheet.fireReads)
    }

    @Test
    fun bridgesAreBuiltWhenTheCoreWasBusy() = runTest(dispatcher) {
        val sheet = FakeSheet()
        val vm = NetWorthViewModel(sheet = sheet, io = dispatcher, wallets = { emptyList() })
        sheet.busyFigures = 2
        vm.rebuildReturns(ChartSeries(emptyList(), emptyList()), emptyMap())
        assertEquals("two busy ones, the answer", 3, sheet.flowReads)
        assertNotNull(vm.bridges)
    }

    @Test
    fun theOriginIsPreliminaryUntilTheHistoryIsLoaded() = runTest(dispatcher) {
        val vm = NetWorthViewModel(sheet = FakeSheet(), io = dispatcher, wallets = { emptyList() })
        val series = ChartSeries(emptyList(), emptyList())
        assertFalse(vm.originPreliminary)
        vm.rebuildReturns(series, emptyMap(), loading = true)
        assertTrue(vm.originPreliminary)
        // The pass ended without a new price: the figures stay, the mark goes.
        vm.rebuildReturns(series, emptyMap(), loading = false)
        assertFalse(vm.originPreliminary)
    }

    @Test
    fun returnsAreAskedAgainWhenTheCoreWasBusy() = runTest(dispatcher) {
        val sheet = FakeSheet()
        sheet.busyFigures = 2
        val coin = ChartSeries(emptyList(), listOf("BTC;2026-12-01;1;0", "BTC;2026-12-02;2;0"))
        val closes = LocalDate(2026, 12, 1).toEpochDays().let { mapOf("BTC" to PriceHistoryProvider.DailyPrices(it, listOf(it to 100.0))) }
        assertNotNull(buildReturns(coin, closes, "", sheet, dispatcher))
        assertEquals("two busy ones, the answer", 3, sheet.metricReads)
        // The figures keep the name they were asked under.
        val figures = object : SheetSource by FakeSheet() {
            override fun returnMetrics(series: List<String>) = listOf("TWR;INSUFFICIENT;1;0")
        }
        assertEquals("Bitcoin", buildReturns(coin, closes, "BTC", figures, dispatcher, benchmarkName = "Bitcoin").state?.benchmarkName)
    }
}
