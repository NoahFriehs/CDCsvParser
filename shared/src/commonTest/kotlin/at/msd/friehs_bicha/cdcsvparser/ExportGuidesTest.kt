package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportGuides
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Every import type a provider export produces has a guide, and every guide belongs to a type. */
class ExportGuidesTest {

    /** The type no provider file produces: the fallback. */
    private val noExport = setOf(AppType.Default)

    @Test
    fun everyImportedTypeHasAGuide() {
        AppType.entries.filterNot { it in noExport }.forEach { type ->
            assertFalse(ExportGuides.forType(type).isEmpty(), "no guide for $type")
        }
        noExport.forEach { assertTrue(ExportGuides.forType(it).isEmpty()) }
    }

    @Test
    fun everyGuideIsReachableFromAType() {
        val reachable = AppType.entries.flatMap { ExportGuides.forType(it) }.toSet()
        assertEquals(ExportGuides.shown.toSet(), reachable)
        // A disabled guide is neither listed nor offered for a type.
        ExportGuides.disabled.forEach { assertFalse(it in reachable || it in ExportGuides.shown) }
    }

    @Test
    fun guidesHaveDistinctContentAndPastCheckDates() {
        val sources = ExportSource.entries
        assertEquals(sources.size, sources.map { it.steps }.toSet().size)
        assertEquals(sources.size, sources.map { it.reads }.toSet().size)
        assertEquals(sources.size, sources.map { it.title }.toSet().size)
        val now = YearMonth.now()
        sources.forEach { assertFalse(it.checked > now, "${it.name} checked in the future") }
    }

    @Test
    fun aBankStatementHasItsOwnGuide() {
        assertTrue(ExportSource.BankCsv in ExportGuides.shown)
        assertEquals(ExportSource.OtherCsv, ExportGuides.forType(AppType.Custom).first())
    }

    @Test
    fun flatexReadsItsTradeConfirmations() {
        assertEquals(listOf(ExportSource.FlatexPdf), ExportGuides.forType(AppType.Flatex))
    }

    @Test
    fun tradeRepublicLeadsWithTheCsv() {
        assertEquals(ExportSource.TrCsv, ExportGuides.forType(AppType.TradeRepublic).first())
    }
}
