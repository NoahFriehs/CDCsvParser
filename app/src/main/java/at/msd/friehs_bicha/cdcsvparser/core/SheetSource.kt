package at.msd.friehs_bicha.cdcsvparser.core

/**
 * The balance-sheet read surface of the core: the net-worth snapshot, the
 * sheet lines per kind and the return metrics. View models hold a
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
}

/** Default [SheetSource]: forwards to [CoreService]. */
object CoreSheet : SheetSource {
    override fun netWorthSnapshot(): List<String> = CoreService.netWorthSnapshot()

    override fun sheetLines(kind: String): List<String> = CoreService.sheetLines(kind)

    override fun returnMetrics(series: List<String>): List<String> = CoreService.returnMetrics(series)
}
