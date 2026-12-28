package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.incomeLines


/**
 * The balance-sheet surface of the core: the net-worth snapshot, the
 * sheet lines per kind, the return metrics, the FIRE tracker and the
 * line edits. View models hold a
 * [SheetSource] instead of calling the [CoreService] companion, so they
 * can be unit-tested with a fake. Every call joins the cpp-core thread:
 * call it off the main thread.
 */
interface SheetSource {
    /** The NW line plus the goal-progress (GP) lines. */
    fun netWorthSnapshot(): List<String>

    /** The sheet lines of one kind ("L", "A", "S", "G", …). */
    fun sheetLines(kind: String): List<String>

    /** The core's return metric lines for a priced series. */
    fun returnMetrics(series: List<String>): List<String>

    /** The FIRE tracker lines over the priced returns series. */
    fun fire(series: List<String>): List<String> = emptyList()

    /** The bank accounts (the core's BANK query). */
    fun bank(): List<String> = emptyList()

    /** The cash flows (the core's FLOWS query). */
    fun flows(): List<String> = emptyList()

    /** The money spent on [currencies] per day ("YYYY-MM-DD;eur", net of sales). */
    fun spentOf(currencies: Collection<String>): List<String> = emptyList()

    /** [spentOf] without the sales. */
    fun paidInOf(currencies: Collection<String>): List<String> = emptyList()

    /** What each security paid out, gross ("YYYY-MM-DD;ISIN;eur"). */
    fun payouts(): List<String> = emptyList()

    /** Dividends and interest (the core's INCOME lines). */
    fun income(): List<String> = emptyList()

    /** Adds or replaces one sheet line; false = the core rejected it. */
    fun upsert(line: String): Boolean = false

    /** Deletes one sheet entry (kind prefix + id); false = nothing deleted. */
    fun delete(kindId: String): Boolean = false
}

/** Default [SheetSource]: forwards to [CoreService]. */
object CoreSheet : SheetSource {
    override fun netWorthSnapshot(): List<String> = CoreService.netWorthSnapshot()

    override fun sheetLines(kind: String): List<String> = CoreService.sheetLines(kind)

    override fun returnMetrics(series: List<String>): List<String> = CoreService.returnMetrics(series)

    override fun fire(series: List<String>): List<String> = CoreService.query("FIRE;" + series.joinToString("|"))

    override fun bank(): List<String> = CoreService.query("BANK")

    override fun flows(): List<String> = CoreService.query("FLOWS")

    override fun spentOf(currencies: Collection<String>): List<String> = CoreService.query("SPENTBY;" + currencies.joinToString("|"))

    override fun paidInOf(currencies: Collection<String>): List<String> = CoreService.query("PAIDIN;" + currencies.joinToString("|"))

    override fun payouts(): List<String> = CoreService.query("PAYOUTS")

    override fun income(): List<String> = incomeLines()

    override fun upsert(line: String): Boolean = CoreService.sheetUpsert(line)

    override fun delete(kindId: String): Boolean = CoreService.sheetDeleteEntry(kindId)
}
