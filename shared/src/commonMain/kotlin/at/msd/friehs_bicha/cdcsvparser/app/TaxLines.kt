package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey

/**
 * The core's tax overview (`coreQuery("TAX;...")`), parsed thin, and the
 * price spec the query takes: the core lists what it needs (`TAXNEEDS`),
 * the app answers from its FX and coin-price histories. Pure (JVM-tested).
 */
object TaxLines {

    data class Year(
        val year: Int,
        val gainsEur: Double,
        val lossesEur: Double,
        val taxFreeAltEur: Double,
        val netEur: Double,
        val estimateEur: Double,
        val disposals: Int,
        val rewards: Int,
        /** Speculation income (§ 31, E1 KZ 801) of sales before 1.3.2022: progressive rate, not in net. */
        val specGainsEur: Double = 0.0,
        val specLossesEur: Double = 0.0,
        /** Lending interest taxed on receipt (27.5 %, E1kv KZ 172); in [netEur]. */
        val incomeEur: Double = 0.0,
    ) {
        val specNetEur: Double get() = specGainsEur - specLossesEur
        val hasSpec: Boolean get() = specGainsEur > 0.0 || specLossesEur > 0.0
    }

    data class Disposal(
        val date: LocalDate,
        val coin: String,
        val qty: Double,
        val proceedsEur: Double,
        val basisEur: Double,
        val gainEur: Double,
        val alt: Boolean,
        /** Held at most a year and sold before 1.3.2022: speculation income. */
        val spec: Boolean = false,
        /** Sold at a provider that withholds the KESt (E1kv "mit KESt-Abzug"). */
        val withheld: Boolean = false,
    )

    /** The securities side of a year (KESt 27.5 %, interest 25 %). */
    data class SecYear(
        val year: Int,
        val gainsEur: Double,
        val lossesEur: Double,
        val dividendsEur: Double,
        val interestEur: Double,
        val netEur: Double,
        val kestEur: Double,
        val withheldEur: Double,
        /** true = the broker withheld the KESt; false = owed through the E1kv. */
        val withheld: Boolean,
        val disposals: Int,
        /** The entered deemed distributions of the funds held at the year's end. */
        val deemedEur: Double = 0.0,
        val settlement: Settlement = if (withheld) Settlement.WITHHELD else Settlement.OWED,
    )

    /** Whether the KESt on a year's securities income was withheld at source, has to be declared, or each for a part. */
    enum class Settlement { WITHHELD, OWED, MIXED }

    /**
     * The year's crypto and securities figures offset (§ 27 Abs 8 EStG):
     * [baseEur] at 27.5 % (losses of one side reduce the other's gains),
     * [interestEur] at 25 % (no loss offset); [estimateEur] = the tax on both,
     * [withheldEur] = what the broker already withheld.
     */
    data class Combined(
        val year: Int,
        val baseEur: Double,
        val interestEur: Double,
        val estimateEur: Double,
        val withheldEur: Double,
    )

    /**
     * A fund held in [year] where nobody withheld; [eur] = its entered deemed
     * distribution, counted on [day] (null = 31 December); [notHeld] = no units
     * were held then, so it is in no figure. From the withholding years on: [covered] = the broker booked it (the
     * entry is not counted); [estimate] = neither booked nor entered.
     */
    data class DeemedFund(
        val year: Int,
        val isin: String,
        val eur: Double?,
        val estimate: DeemedEstimate? = null,
        val covered: Boolean = false,
        val day: LocalDate? = null,
        val notHeld: Boolean = false,
    )

    /** What an ISIN stands for in the tax: its E1kv point, and whether deemed distributions apply. */
    enum class AssetKind { SHARE, FUND, DERIVATIVE }

    /** [entered] = the user's choice, not read off the name. */
    data class SecurityKind(val isin: String, val kind: AssetKind, val entered: Boolean)

    /** How a deemed distribution was estimated: SHARE = the fund's last broker row per share, FLAT = the flat rule's upper bound. */
    enum class EstimateMethod { SHARE, FLAT, NONE }

    /** An estimate in no total; [eur] / [perShare] null = no price ([EstimateMethod.NONE]); [sourceDay] = the broker row (SHARE). */
    data class DeemedEstimate(
        val qty: Double,
        val eur: Double?,
        val method: EstimateMethod,
        val perShare: Double?,
        val sourceDay: LocalDate?,
    )

    data class SecDisposal(
        val date: LocalDate,
        val isin: String,
        val qty: Double,
        val proceedsEur: Double,
        val basisEur: Double,
        val gainEur: Double,
        /** Bought before the tax on realized gains (2011, derivatives April 2012): in no total. */
        val taxFree: Boolean = false,
        /** The E1kv Kennzahl it goes into; null = in none (tax-free, or before the first checked form). */
        val kennzahl: Int? = null,
    )

    data class Overview(
        val years: List<Year>,
        val disposals: List<Disposal>,
        /** Coin -> quantity sold beyond the known lots (valued at basis 0). */
        val uncovered: Map<String, Double>,
        /** "USD 2024-03-01" / "BTC 2020-01-01": values the core had to take as 0. */
        val missingPrices: List<String>,
        /** Row kind -> count of rows the rules do not cover. */
        val skipped: Map<String, Int>,
        val secYears: List<SecYear> = emptyList(),
        val secDisposals: List<SecDisposal> = emptyList(),
        /** Years a fund was held where nobody withheld, with no deemed distribution entered. */
        val deemedYears: List<Int> = emptyList(),
        /** The funds those years held, each with its entered amount (the entry card). */
        val deemedFunds: List<DeemedFund> = emptyList(),
        /** The rows behind a figure ("SELL:2024", "DIV:2025", "SKIPPED:<kind>" -> transaction ids). */
        val rows: Map<String, List<Int>> = emptyMap(),
        /** Year -> statement sales with a gain and no broker tax row (proceeds possibly net of tax). */
        val netSales: Map<Int, Int> = emptyMap(),
        /** Year -> missing prices its figures count as 0 (the estimate is a lower bound at best). */
        val incomplete: Map<Int, Int> = emptyMap(),
        /** Year -> deposits with no matching withdrawal of the user's own (valued on arrival). */
        val unpairedIn: Map<Int, Int> = emptyMap(),
        /** Year -> coins received as a payment, EUR (income tax, not KESt). */
        val otherIncome: Map<Int, Double> = emptyMap(),
        /** "BTC 2024-03-01": gifts without the donor's cost (counted at 0 €). */
        val giftBasis: List<String> = emptyList(),
        /** Year -> crypto and securities offset in one estimate. */
        val combined: Map<Int, Combined> = emptyMap(),
        /** Year -> sales and gifts of Bitpanda shares, ETFs and metals, in no figure. */
        val leftOut: Map<Int, Int> = emptyMap(),
        val securityKinds: List<SecurityKind> = emptyList(),
        /** The years with a sale beyond the known lots ([uncovered] has no year). */
        val uncoveredIn: Set<Int> = emptySet(),
    ) {
        private val figureYears: Set<Int>
            get() = (years.map { it.year } + secYears.map { it.year } + deemedFunds.map { it.year } + otherIncome.keys +
                leftOut.keys).toSet()

        /** Every year with a crypto or a securities figure or an unmatched deposit, newest first. */
        val allYears: List<Int>
            get() = (figureYears + unpairedIn.keys).sortedDescending()

        /** False for a year listed only for its unmatched deposits: nothing in it was sold or earned. */
        fun hasFigures(year: Int): Boolean = year in figureYears
    }

    /** Something the figures of a year rest on that the user has to look at before filing them. */
    sealed interface Check {
        data class GiftBasis(val coin: String, val day: String) : Check
        data class UnpairedIn(val count: Int) : Check
        data class Uncovered(val coin: String, val qty: Double) : Check
        data class Skipped(val kind: String, val count: Int) : Check
    }

    /** The checks the E1kv's own notes do not name, for the filing of [year]. */
    fun filingChecks(o: Overview, year: Int): List<Check> = buildList {
        o.giftBasis.forEach { gift ->
            val day = gift.substringAfterLast(' ')
            // A gift of a later year is in no sale of this one.
            val giftYear = runCatching { LocalDate.parse(day).year }.getOrNull()
            if (giftYear == null || giftYear <= year) add(Check.GiftBasis(gift.substringBeforeLast(' '), day))
        }
        o.unpairedIn[year]?.let { add(Check.UnpairedIn(it)) }
        // The amounts are sums over all years: they concern the years such a sale is in.
        if (o.uncoveredIn.isEmpty() || year in o.uncoveredIn) {
            o.uncovered.forEach { (coin, qty) -> add(Check.Uncovered(coin, qty)) }
        }
        o.skipped.forEach { (kind, count) -> add(Check.Skipped(kind, count)) }
    }

    /** The first year the Neu-first choice can change a sale (the new regime begins 1.3.2022). */
    const val NEU_FIRST_FROM_YEAR = 2022

    /** The sheet line that makes [year]'s sales take Neu lots before Alt ones (the taxpayer's choice). */
    fun neuFirstLine(year: Int): String = "TO;n$year;$year;NEUFIRST"

    /** The delete key of [neuFirstLine]. */
    fun neuFirstKey(year: Int): String = "TOn$year"

    /** The years [neuFirstLine] is set for, from the sheet's `TO` lines. */
    fun neuFirstYears(sheetLines: List<String>): Set<Int> = sheetLines.mapNotNull { line ->
        val f = line.split(';')
        if (f.size == 4 && f[0] == "TO" && f[3] == "NEUFIRST") f[2].toIntOrNull() else null
    }.toSet()

    /** The sheet line of one fund's deemed distribution: one entry per year and fund; [day] null = 31 December. */
    fun deemedLine(year: Int, isin: String, eur: Double, day: LocalDate? = null): String =
        "DD;${deemedId(year, isin)};$year;$isin;${LiabilityLine.formatDecimal(eur)}" + day?.let { ";$it" }.orEmpty()

    /** The sheet line of the user's word on what [isin] is, and its delete key. */
    fun assetKindLine(isin: String, kind: AssetKind): String = "AK;$isin;$isin;${kind.name}"

    fun assetKindKey(isin: String): String = "AK$isin"

    /** The delete key of [deemedLine]. */
    fun deemedKey(year: Int, isin: String): String = "DD" + deemedId(year, isin)

    private fun deemedId(year: Int, isin: String) = "$year-$isin"

    /** A typed EUR amount ("12,50" or "12.50"); null = not a finite amount >= 0. */
    fun parseAmount(text: String): Double? =
        TypedNumber.parse(text)?.takeIf { it.isFinite() && it >= 0.0 }

    fun parse(lines: List<String>): Overview {
        val years = ArrayList<Year>()
        val disposals = ArrayList<Disposal>()
        val uncovered = LinkedHashMap<String, Double>()
        val uncoveredIn = mutableSetOf<Int>()
        val missing = ArrayList<String>()
        val skipped = LinkedHashMap<String, Int>()
        val netSales = mutableMapOf<Int, Int>()
        val unpairedIn = mutableMapOf<Int, Int>()
        val incomplete = mutableMapOf<Int, Int>()
        val leftOut = mutableMapOf<Int, Int>()
        val otherIncome = mutableMapOf<Int, Double>()
        val giftBasis = ArrayList<String>()
        val combined = mutableMapOf<Int, Combined>()
        val secYears = ArrayList<SecYear>()
        val secDisposals = ArrayList<SecDisposal>()
        val deemed = ArrayList<Int>()
        val deemedFunds = ArrayList<DeemedFund>()
        val rows = LinkedHashMap<String, List<Int>>()
        val securityKinds = ArrayList<SecurityKind>()
        val declared = mutableSetOf<Int>()
        val settled = mutableSetOf<Int>()
        val dropped = DroppedLines("TaxLines")
        for (line in lines) {
            if (line.startsWith("TI;")) {
                // The ref may hold any text; the ids are the last field.
                val cut = line.lastIndexOf(';')
                if (cut > 3) rows[line.substring(3, cut)] = line.substring(cut + 1).split(',').mapNotNull { it.toIntOrNull() }
                continue
            }
            val f = line.split(';')
            when (f.firstOrNull()) {
                "TY" -> if (dropped.fits("TY", f.size == 9 || f.size == 11 || f.size == 12)) {
                    val n = f.subList(2, 7).map { it.toDoubleOrNull() }
                    val year = f[1].toIntOrNull()
                    val d = f[7].toIntOrNull()
                    val r = f[8].toIntOrNull()
                    val spec = if (f.size >= 11) listOf(f[9].toDoubleOrNull(), f[10].toDoubleOrNull()) else listOf(0.0, 0.0)
                    val income = if (f.size == 12) f[11].toDoubleOrNull() else 0.0
                    if (year != null && d != null && r != null && n.all { it != null } && spec.all { it != null } &&
                        income != null
                    ) {
                        years.add(Year(year, n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4]!!, d, r, spec[0]!!, spec[1]!!, income))
                    }
                }
                "TC" -> if (dropped.fits("TC", f.size == 6)) {
                    val year = f[1].toIntOrNull()
                    val n = f.subList(2, 6).map { it.toDoubleOrNull() }
                    if (year != null && n.all { it != null }) combined[year] = Combined(year, n[0]!!, n[1]!!, n[2]!!, n[3]!!)
                }
                "TD" -> if (dropped.fits("TD", f.size == 8 || f.size == 9 && f[8] == "D")) {
                    val date = runCatching { LocalDate.parse(f[1]) }.getOrNull()
                    val n = f.subList(3, 7).map { it.toDoubleOrNull() }
                    if (date != null && n.all { it != null } && f[7] in setOf("ALT", "NEU", "SPEC")) {
                        disposals.add(Disposal(date, f[2], n[0]!!, n[1]!!, n[2]!!, n[3]!!, f[7] == "ALT", f[7] == "SPEC", f.size == 9))
                    }
                }
                "TS" -> if (dropped.fits("TS", f.size == 12)) {
                    val n = f.subList(2, 9).map { it.toDoubleOrNull() }
                    val year = f[1].toIntOrNull()
                    val d = f[10].toIntOrNull()
                    val deemedEur = f[11].toDoubleOrNull()
                    if (year != null && d != null && deemedEur != null && n.all { it != null } &&
                        (f[9] == "WITHHELD" || f[9] == "OWED")
                    ) {
                        secYears.add(
                            SecYear(year, n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4]!!, n[5]!!, n[6]!!, f[9] == "WITHHELD", d, deemedEur),
                        )
                    }
                }
                // A scope with income in it (its last field is the tax alone).
                "TK" -> if (dropped.fits("TK", f.size >= 10) && f.subList(3, 9).any { (it.toDoubleOrNull() ?: 0.0) != 0.0 }) {
                    f[1].toIntOrNull()?.let { if (f[2] == "D") settled.add(it) else declared.add(it) }
                }
                "TOI" -> if (dropped.fits("TOI", f.size == 3)) {
                    val year = f[1].toIntOrNull()
                    val eur = f[2].toDoubleOrNull()
                    if (year != null && eur != null) otherIncome[year] = eur
                }
                "TDF" -> if (dropped.fits("TDF", f.size in 4..6)) {
                    val year = f[1].toIntOrNull()
                    val eur = if (f[3] == "-") null else f[3].toDoubleOrNull()
                    val day = f.getOrNull(4)?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() }
                    if (year != null && (f[3] == "-" || eur != null)) {
                        deemedFunds.add(DeemedFund(year, f[2], eur, day = day, notHeld = f.getOrNull(5) == "NOTHELD"))
                    }
                }
                "TSK" -> if (dropped.fits("TSK", f.size == 4)) {
                    AssetKind.entries.firstOrNull { it.name == f[2] }?.let { securityKinds.add(SecurityKind(f[1], it, f[3] == "SET")) }
                }
                "TDE" -> if (dropped.fits("TDE", f.size == 8)) {
                    val year = f[1].toIntOrNull()
                    val qty = f[3].toDoubleOrNull()
                    val method = EstimateMethod.entries.firstOrNull { it.name == f[5] }
                    if (year != null && qty != null && method != null) {
                        val day = if (f[7] == "-") null else runCatching { LocalDate.parse(f[7]) }.getOrNull()
                        val estimate = DeemedEstimate(qty, f[4].toDoubleOrNull(), method, f[6].toDoubleOrNull(), day)
                        deemedFunds.add(DeemedFund(year, f[2], null, estimate = estimate))
                    }
                }
                "TDC" -> if (dropped.fits("TDC", f.size == 4)) {
                    val year = f[1].toIntOrNull()
                    val eur = f[3].toDoubleOrNull()
                    if (year != null && eur != null) deemedFunds.add(DeemedFund(year, f[2], eur, covered = true))
                }
                "TSD" -> if (dropped.fits("TSD", f.size == 8)) {
                    val date = runCatching { LocalDate.parse(f[1]) }.getOrNull()
                    val n = f.subList(3, 7).map { it.toDoubleOrNull() }
                    if (date != null && n.all { it != null }) {
                        secDisposals.add(SecDisposal(date, f[2], n[0]!!, n[1]!!, n[2]!!, n[3]!!, taxFree = f[7] == "ALT", kennzahl = f[7].toIntOrNull()))
                    }
                }
                "TW" -> when {
                    !dropped.fits("TW", f.size == 4) -> Unit
                    f.size == 4 && f[1] == "DEEMED" -> f[2].toIntOrNull()?.let { deemed.add(it) }
                    f.size == 4 && f[1] == "UNCOVERED" -> f[3].toDoubleOrNull()?.let { uncovered[f[2]] = it }
                    f.size == 4 && f[1] == "UNCOVEREDIN" -> f[2].toIntOrNull()?.let { uncoveredIn.add(it) }
                    f.size == 4 && f[1] == "NOPRICE" -> missing.add("${f[2]} ${f[3]}")
                    f.size == 4 && f[1] == "GIFTBASIS" -> giftBasis.add("${f[2]} ${f[3]}")
                    f.size == 4 && f[1] == "SKIPPED" -> f[3].toIntOrNull()?.let { skipped[f[2]] = it }
                    f.size == 4 && f[1] == "NETSALE" -> {
                        val year = f[2].toIntOrNull()
                        val count = f[3].toIntOrNull()
                        if (year != null && count != null) netSales[year] = count
                    }
                    f.size == 4 && f[1] == "UNPAIREDIN" -> {
                        val year = f[2].toIntOrNull()
                        val count = f[3].toIntOrNull()
                        if (year != null && count != null && count > 0) unpairedIn[year] = count
                    }
                    f.size == 4 && f[1] == "LEFTOUT" -> {
                        val year = f[2].toIntOrNull()
                        val count = f[3].toIntOrNull()
                        if (year != null && count != null && count > 0) leftOut[year] = count
                    }
                    f.size == 4 && f[1] == "INCOMPLETE" -> {
                        val year = f[2].toIntOrNull()
                        val count = f[3].toIntOrNull()
                        if (year != null && count != null && count > 0) incomplete[year] = count
                    }
                }
            }
        }
        dropped.report()
        return Overview(
            years.sortedByDescending { it.year }, disposals, uncovered, missing, skipped,
            secYears.map { it.copy(settlement = settlementOf(it, it.year in settled, it.year in declared)) }
                .sortedByDescending { it.year },
            secDisposals, deemed, deemedFunds, rows, netSales.sortedByKey(),
            incomplete.sortedByKey(), unpairedIn.sortedByKey(), otherIncome.sortedByKey(), giftBasis, combined.sortedByKey(),
            leftOut.sortedByKey(), securityKinds, uncoveredIn,
        )
    }

    private fun settlementOf(year: SecYear, atSource: Boolean, toDeclare: Boolean): Settlement = when {
        atSource && toDeclare -> Settlement.MIXED
        atSource -> Settlement.WITHHELD
        toDeclare -> Settlement.OWED
        else -> year.settlement
    }

    /**
     * The `TAX;` argument for [needs] (`FX;<cur>;<day>` / `PX;<coin>;<day>`):
     * each answered with the last close at or before the day, at most
     * [maxGapDays] back (a weekend for FX); an unanswerable need is left out
     * and the core reports it.
     */
    fun priceSpec(
        needs: List<String>,
        fx: Map<String, List<Pair<Long, Double>>>,
        coins: Map<String, List<Pair<Long, Double>>>,
        maxGapDays: Long = 7,
        manual: Map<String, Double> = emptyMap(),
    ): String = needs.mapNotNull { need ->
        // The history first: an entered price only fills a day it cannot answer.
        val price = historyPrice(need, fx, coins, maxGapDays) ?: manual[need] ?: return@mapNotNull null
        "$need;$price"
    }.joinToString("|")

    /** The history's answer to [need] (the last close at most [maxGapDays] before its day); null = none. */
    fun historyPrice(
        need: String,
        fx: Map<String, List<Pair<Long, Double>>>,
        coins: Map<String, List<Pair<Long, Double>>>,
        maxGapDays: Long = 7,
    ): Double? {
        val f = need.split(';')
        if (f.size != 3) return null
        val day = runCatching { LocalDate.parse(f[2]).toEpochDays() }.getOrNull() ?: return null
        val series = (if (f[0] == "FX") fx else coins)[f[1]] ?: return null
        val close = series.lastOrNull { it.first <= day && it.second > 0.0 } ?: return null
        if (day - close.first > maxGapDays) return null
        return close.second
    }
}
