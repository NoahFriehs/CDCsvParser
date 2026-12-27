package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.plusMonths
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/**
 * The core's income view (`coreQuery("INCOME;<prices>")`): payments per
 * month, per source (an ISIN, the cash account's interest or other income)
 * with the cadence and the next 12 months, the totals and the expected
 * payments. Parsed thin and pure (JVM-tested); the math is the core's.
 */
object IncomeLines {

    const val CASH = "CASH"
    const val OTHER = "OTHER"

    enum class Cadence { MONTHLY, QUARTERLY, SEMIANNUAL, ANNUAL, IRREGULAR }

    data class Month(val month: YearMonth, val grossEur: Double, val taxEur: Double, val netEur: Double)

    data class Source(
        val source: String,
        val gross12mEur: Double,
        val grossAllEur: Double,
        val payments: Int,
        val cadence: Cadence,
        val lastDay: LocalDate,
        val projectedEur: Double,
    )

    data class Expected(val day: LocalDate, val source: String, val grossEur: Double)

    data class Data(
        val months: List<Month>,
        val sources: List<Source>,
        val gross12mEur: Double,
        val net12mEur: Double,
        val projectedEur: Double,
        val expected: List<Expected>,
        /** "M:2025-03" / "S:<source>" -> the row ids behind it. */
        val rows: Map<String, List<Int>>,
        /** Foreign payments valued 0 for a missing exchange rate. */
        val unpriced: Int,
        /** Sources projected at the amount paid (no purchase known when they paid). */
        val noQty: Set<String>,
    ) {
        val isEmpty: Boolean get() = months.isEmpty()
    }

    fun parse(lines: List<String>): Data {
        val months = mutableListOf<Month>()
        val sources = mutableListOf<Source>()
        val expected = mutableListOf<Expected>()
        val rows = LinkedHashMap<String, List<Int>>()
        var totals = Triple(0.0, 0.0, 0.0)
        var unpriced = 0
        val noQty = mutableSetOf<String>()
        val dropped = DroppedLines("IncomeLines")
        for (line in lines) {
            val f = line.split(';')
            when (f[0]) {
                "IM" -> if (dropped.fits("IM", f.size == 5)) {
                    val m = runCatching { YearMonth.parse(f[1]) }.getOrNull() ?: continue
                    val gross = f[2].toDoubleOrNull() ?: continue
                    val tax = f[3].toDoubleOrNull() ?: continue
                    val net = f[4].toDoubleOrNull() ?: continue
                    months += Month(m, gross, tax, net)
                }
                "IS" -> if (dropped.fits("IS", f.size == 8)) {
                    sources += Source(
                        source = f[1],
                        gross12mEur = f[2].toDoubleOrNull() ?: continue,
                        grossAllEur = f[3].toDoubleOrNull() ?: continue,
                        payments = f[4].toIntOrNull() ?: continue,
                        cadence = Cadence.entries.firstOrNull { it.name == f[5] } ?: Cadence.IRREGULAR,
                        lastDay = runCatching { LocalDate.parse(f[6]) }.getOrNull() ?: continue,
                        projectedEur = f[7].toDoubleOrNull() ?: continue,
                    )
                }
                "IT" -> if (dropped.fits("IT", f.size == 4)) {
                    totals = Triple(
                        f[1].toDoubleOrNull() ?: continue,
                        f[2].toDoubleOrNull() ?: continue,
                        f[3].toDoubleOrNull() ?: continue,
                    )
                }
                "IX" -> if (dropped.fits("IX", f.size == 4)) {
                    val day = runCatching { LocalDate.parse(f[1]) }.getOrNull() ?: continue
                    expected += Expected(day, f[2], f[3].toDoubleOrNull() ?: continue)
                }
                "II" -> if (dropped.fits("II", f.size == 3)) rows[f[1]] = f[2].split(',').mapNotNull { it.toIntOrNull() }
                "IW" -> if (dropped.fits("IW", f.size == 3)) {
                    when (f[1]) {
                        "NOPRICE" -> unpriced = f[2].toIntOrNull() ?: 0
                        "NOQTY" -> noQty += f[2]
                    }
                }
            }
        }
        dropped.report()
        return Data(months, sources, totals.first, totals.second, totals.third, expected, rows, unpriced, noQty)
    }

    /**
     * The chart's months: every month from [months] back to [count] months
     * before [current], the ones without a payment at 0 (a gap is a month
     * that paid nothing, not a missing value).
     */
    fun chartMonths(months: List<Month>, current: YearMonth, count: Int = 24): List<Pair<YearMonth, Double>> {
        if (months.isEmpty()) return emptyList()
        val byMonth = months.associate { it.month to it.grossEur }
        val start = maxOf(months.minOf { it.month }, current.minusMonths(count - 1L))
        val out = ArrayList<Pair<YearMonth, Double>>()
        var m = start
        while (m <= current) {
            out += m to (byMonth[m] ?: 0.0)
            m = m.plusMonths(1)
        }
        return out
    }
}
