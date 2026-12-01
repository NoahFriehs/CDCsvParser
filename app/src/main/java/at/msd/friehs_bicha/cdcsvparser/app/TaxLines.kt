package at.msd.friehs_bicha.cdcsvparser.app

import java.time.LocalDate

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
    )

    data class Disposal(
        val date: LocalDate,
        val coin: String,
        val qty: Double,
        val proceedsEur: Double,
        val basisEur: Double,
        val gainEur: Double,
        val alt: Boolean,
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
    )

    fun parse(lines: List<String>): Overview {
        val years = ArrayList<Year>()
        val disposals = ArrayList<Disposal>()
        val uncovered = LinkedHashMap<String, Double>()
        val missing = ArrayList<String>()
        val skipped = LinkedHashMap<String, Int>()
        for (line in lines) {
            val f = line.split(';')
            when (f.firstOrNull()) {
                "TY" -> if (f.size == 9) {
                    val n = f.subList(2, 7).map { it.toDoubleOrNull() }
                    val year = f[1].toIntOrNull()
                    val d = f[7].toIntOrNull()
                    val r = f[8].toIntOrNull()
                    if (year != null && d != null && r != null && n.all { it != null }) {
                        years.add(Year(year, n[0]!!, n[1]!!, n[2]!!, n[3]!!, n[4]!!, d, r))
                    }
                }
                "TD" -> if (f.size == 8) {
                    val date = runCatching { LocalDate.parse(f[1]) }.getOrNull()
                    val n = f.subList(3, 7).map { it.toDoubleOrNull() }
                    if (date != null && n.all { it != null } && (f[7] == "ALT" || f[7] == "NEU")) {
                        disposals.add(Disposal(date, f[2], n[0]!!, n[1]!!, n[2]!!, n[3]!!, f[7] == "ALT"))
                    }
                }
                "TW" -> when {
                    f.size == 4 && f[1] == "UNCOVERED" -> f[3].toDoubleOrNull()?.let { uncovered[f[2]] = it }
                    f.size == 4 && f[1] == "NOPRICE" -> missing.add("${f[2]} ${f[3]}")
                    f.size == 4 && f[1] == "SKIPPED" -> f[3].toIntOrNull()?.let { skipped[f[2]] = it }
                }
            }
        }
        return Overview(years.sortedByDescending { it.year }, disposals, uncovered, missing, skipped)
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
    ): String = needs.mapNotNull { need ->
        val f = need.split(';')
        if (f.size != 3) return@mapNotNull null
        val day = runCatching { LocalDate.parse(f[2]).toEpochDay() }.getOrNull() ?: return@mapNotNull null
        val series = (if (f[0] == "FX") fx else coins)[f[1]] ?: return@mapNotNull null
        val close = series.lastOrNull { it.first <= day && it.second > 0.0 } ?: return@mapNotNull null
        if (day - close.first > maxGapDays) return@mapNotNull null
        "$need;${close.second}"
    }.joinToString("|")
}
