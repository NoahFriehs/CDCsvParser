package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.startOfYear
import at.msd.friehs_bicha.cdcsvparser.util.withDayOfMonth
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

/**
 * What changed a period's net worth, as a bridge from the start to the end:
 * the bank's income, the spending (spend, fees, cash taken out), the market
 * (the portfolio's change minus the money put in), the balance sheet's
 * change and the rest ("other"), which makes the steps add up exactly.
 * Money moved from the bank into the portfolio is no step: it leaves one
 * and enters the other.
 *
 * Net worth here = the priced portfolio incl. the EUR cash (`R` lines, a
 * negative buffer already 0) + the bank balance (`BD`) + the sheet value
 * (`SV`), each the last value at or before the day - the chart's sum. Pure
 * (JVM-tested); the caller runs it off the main thread.
 */
object NetWorthBridge {

    enum class Kind { THIS_MONTH, THIS_YEAR, LAST_12_MONTHS, YEAR }

    /** A period; [year] only for [Kind.YEAR]. */
    data class Period(val kind: Kind, val year: Int = 0)

    data class Bridge(
        val period: Period,
        val from: LocalDate,
        val to: LocalDate,
        val startEur: Double,
        val endEur: Double,
        /** null = no bank month in the period: income and spending are unknown (in [otherEur]). */
        val incomeEur: Double?,
        /** Negative: spend + fees + cash taken out. */
        val spendingEur: Double?,
        val marketEur: Double,
        /** null = the sheet was not recorded at the start: left out of start and end. */
        val sheetEur: Double?,
        val otherEur: Double,
        /** The money put into the portfolio (part of the move, not a step). */
        val putInEur: Double,
        /** The first bank month when the bank data starts inside the period. */
        val bankFrom: YearMonth?,
    )

    /** The periods offered on [today]: this month, this year, the last 12 months, then each earlier year back to [firstDay]. */
    fun periods(firstDay: LocalDate?, today: LocalDate): List<Period> {
        // In December the last twelve months are this year: one period, not the same figures twice.
        val fixed = listOf(Period(Kind.LAST_12_MONTHS), Period(Kind.THIS_YEAR), Period(Kind.THIS_MONTH))
            .distinctBy { range(it, today) }
            .map { if (range(it, today) == range(Period(Kind.THIS_YEAR), today)) Period(Kind.THIS_YEAR) else it }
        if (firstDay == null) return fixed
        return fixed + (today.year - 1 downTo firstDay.year).map { Period(Kind.YEAR, it) }
    }

    /** The first and last day of [period] on [today] (an open period ends today). */
    fun range(period: Period, today: LocalDate): Pair<LocalDate, LocalDate> = when (period.kind) {
        Kind.THIS_MONTH -> today.withDayOfMonth(1) to today
        Kind.THIS_YEAR -> today.startOfYear() to today
        Kind.LAST_12_MONTHS -> today.withDayOfMonth(1).minusMonths(11) to today
        Kind.YEAR -> LocalDate(period.year, 1, 1) to minOf(LocalDate(period.year, 12, 31), today)
    }

    /**
     * The bridge of [period]: [priced] = the `R;<day>;<V>;<CF>` lines,
     * [bank] = the bank balance per day, [sheetLines] carry the `SV`
     * records ([sheetEmpty] = no sheet entries: the sheet is a real 0),
     * [months] = the FLOWS months. [estimatedUntil] = the last day whose
     * prices are back-filled, [liveOnlyEur] = today's value of holdings
     * without any history: on the last line only, it is no market gain.
     * null = no portfolio, bank or sheet value at all, or a period that
     * would rest on estimated prices.
     */
    fun build(
        period: Period,
        today: LocalDate,
        priced: List<String>,
        bank: List<Pair<LocalDate, Double>>,
        sheetLines: List<String>,
        sheetEmpty: Boolean,
        months: List<FlowLines.Month>,
        estimatedUntil: LocalDate? = null,
        liveOnlyEur: Double = 0.0,
    ): Bridge? {
        val days = priced.mapNotNull { parseR(it) }.sortedBy { it.day }
        if (days.isEmpty() && bank.isEmpty() && sheetEmpty) return null
        val (from, to) = range(period, today)
        val before = from.minusDays(1)
        fun valueAt(day: LocalDate) = days.lastOrNull { it.day <= day }?.value ?: 0.0
        fun bankAt(day: LocalDate) = bank.lastOrNull { it.first <= day }?.second ?: 0.0
        val putIn = days.filter { it.day in from..to }.sumOf { it.flow }
        if (estimatedUntil != null && estimatedUntil >= before &&
            (valueAt(before) != 0.0 || days.any { it.day in from..minOf(to, estimatedUntil) && (it.value != 0.0 || it.flow != 0.0) })
        ) {
            return null
        }
        val unknownBefore = if (days.lastOrNull()?.let { it.day in from..to } == true) liveOnlyEur else 0.0
        val market = valueAt(to) - valueAt(before) - putIn - unknownBefore

        // Empty today, but recorded before (a loan paid off): the records say what it was.
        val neverUsed = sheetEmpty && sheetLines.none { it.startsWith("SV;") && (it.substringAfterLast(';').toDoubleOrNull() ?: 0.0) != 0.0 }
        val sheetStart = if (neverUsed) 0.0 else NetWorthSnapshot.sheetValueAt(sheetLines, before)
        val sheetEnd = if (sheetEmpty && (neverUsed || to >= today)) 0.0 else NetWorthSnapshot.sheetValueAt(sheetLines, to)
        val sheet = if (sheetStart != null && sheetEnd != null) sheetEnd - sheetStart else null

        val first = from.yearMonth
        val last = to.yearMonth
        val inPeriod = months.filter { it.bank && it.month >= first && it.month <= last }
        val income = inPeriod.takeIf { it.isNotEmpty() }?.sumOf { it.incomeEur }
        val spending = inPeriod.takeIf { it.isNotEmpty() }?.sumOf { -(it.spendEur + it.feesEur + it.cashEur) }
        val bankFrom = inPeriod.minOfOrNull { it.month }?.takeIf { it > first }

        val start = valueAt(before) + bankAt(before) + (if (sheet != null) sheetStart!! else 0.0)
        val end = valueAt(to) + bankAt(to) + (if (sheet != null) sheetEnd!! else 0.0)
        val other = end - start - (income ?: 0.0) - (spending ?: 0.0) - market - (sheet ?: 0.0)
        return Bridge(period, from, to, start, end, income, spending, market, sheet, other, putIn, bankFrom)
    }

    private data class Day(val day: LocalDate, val value: Double, val flow: Double)

    private fun parseR(line: String): Day? {
        val f = line.split(';')
        if (f.size < 4 || f[0] != "R") return null
        val day = runCatching { LocalDate.parse(f[1]) }.getOrNull() ?: return null
        val value = f[2].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        val flow = f[3].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
        return Day(day, value, flow)
    }
}
