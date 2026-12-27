package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The readers on lines the core's own suite writes and checks (`resources/core`, copied from its fixtures). */
class CoreLinesTest {

    private val log = DroppedLines.onDropped
    private val dropped = LinkedHashMap<String, Map<String, Int>>()

    init {
        DroppedLines.onDropped = { reader, counts -> dropped[reader] = counts.toMap() }
    }

    @After
    fun restoreLog() {
        DroppedLines.onDropped = log
    }

    private fun lines(name: String): List<String> =
        requireNotNull(javaClass.classLoader?.getResourceAsStream("core/lines_$name.txt")) { name }
            .bufferedReader().readLines().filter { it.isNotEmpty() }

    private fun List<String>.of(kind: String) = count { it.substringBefore(';') == kind }

    @Test
    fun `the tax lines are read whole`() {
        val core = lines("tax")
        val o = TaxLines.parse(core)
        assertEquals(core.of("TY"), o.years.size)
        assertEquals(core.of("TD"), o.disposals.size)
        assertEquals(core.of("TSD"), o.secDisposals.size)
        assertEquals(core.of("TSK"), o.securityKinds.size)
        assertEquals(core.of("TDF") + core.of("TDE") + core.of("TDC"), o.deemedFunds.size)
        assertTrue(o.secDisposals.isNotEmpty() && o.secDisposals.all { it.kennzahl != null })
        assertEquals(emptyMap<String, Any>(), dropped)
    }

    @Test
    fun `the E1kv lines are read whole`() {
        val core = lines("e1kv")
        val years = E1kvLines.parse(core).values
        assertEquals(core.of("KZ"), years.sumOf { it.kz.size })
        assertEquals(core.of("KN"), years.sumOf { it.notes.size })
        assertEquals(emptyMap<String, Any>(), dropped)
    }

    @Test
    fun `the income lines are read whole`() {
        val core = lines("income")
        val data = IncomeLines.parse(core)
        assertEquals(core.of("IM"), data.months.size)
        assertEquals(core.of("IS"), data.sources.size)
        assertEquals(core.of("IX"), data.expected.size)
        assertEquals(emptyMap<String, Any>(), dropped)
    }

    @Test
    fun `the flow lines are read whole`() {
        val core = lines("flows")
        val data = FlowLines.parse(core)
        assertEquals(core.of("FM"), data.months.size)
        assertEquals(core.of("FS"), data.flows.size)
        assertEquals(core.of("FD"), data.destinations.size)
        assertEquals(core.of("FK"), data.links.size)
        assertEquals(core.of("FU"), data.unmatched.size)
        assertEquals(core.of("FG"), data.recipients.size)
        assertEquals(data.recipients.associate { it.name to it.payments }, data.unmatched.groupingBy { it.recipient }.eachCount())
        assertEquals(core.of("FA"), data.subscriptions.size)
        assertEquals(core.of("FX"), data.found.size)
        assertEquals(core.of("FQ"), data.suggested.size)
        assertEquals(core.of("FP"), data.salaries.size)
        assertEquals(emptyMap<String, Any>(), dropped)
    }

    @Test
    fun `the wrap-up lines are read whole`() {
        assertTrue(WrapUpLines.parse(lines("wrapup")) != null)
        assertEquals(emptyMap<String, Any>(), dropped)
    }

    @Test
    fun `a line of a changed format is named, not only missing`() {
        TaxLines.parse(lines("tax").map { if (it.startsWith("TSD;")) "$it;new" else it })
        assertEquals(mapOf("TSD" to lines("tax").of("TSD")), dropped["TaxLines"])
    }
}
