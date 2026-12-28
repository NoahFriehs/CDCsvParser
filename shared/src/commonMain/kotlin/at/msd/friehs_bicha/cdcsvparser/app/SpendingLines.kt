package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.yearMonth

/**
 * The JVM mirror of the core's spending views (`coreQuery`) and of the
 * user-editable sheet kinds behind them: the merchant category override
 * (`CM`), the merchant merge (`MA`) and the monthly budget (`BG`). The core owns the vocabulary, the
 * categorization and every figure; this file only builds and parses lines.
 */
object SpendingLines {
    const val KIND_OVERRIDE = "CM"
    const val KIND_BUDGET = "BG"
    const val KIND_MERGE = "MA"

    /** The core's category tokens, display order (the core's `CATEGORIES` query returns the same). */
    val CATEGORIES = listOf(
        "GROCERIES", "DINING", "TRANSPORT", "SHOPPING", "SUBSCRIPTIONS", "UTILITIES",
        "ENTERTAINMENT", "TRAVEL", "HEALTH", "HOUSING", "INSURANCE", "LOANS", "TAXES", "CASH", "OTHER",
    )

    /** The core's word for every month at once in `SPEND` and `MERCHANTS`. */
    const val ALL_MONTHS = "ALL"

    /** The query for the rows behind [merchant] (its shown name), all months. */
    fun merchantRowsQuery(merchant: String): String = "MERCHANTROWS;" + LiabilityLine.escapeField(merchant)

    /** `MROW;<transactionId>` lines. */
    fun parseMerchantRows(lines: List<String>): List<Int> =
        lines.mapNotNull { line -> line.split(';').takeIf { it.size == 2 && it[0] == "MROW" }?.get(1)?.toIntOrNull() }

    data class CategorySpend(val category: String, val eur: Double, val payments: Int)

    data class MerchantSpend(
        val merchant: String,
        val category: String,
        val eur: Double,
        val payments: Int,
        val overridden: Boolean,
    )

    /** One merchant merge: [from] joined the merchant shown as [group]. */
    data class Merge(val id: String, val from: String, val group: String)

    enum class Cadence { WEEKLY, MONTHLY, YEARLY, DAYS }

    data class Recurring(
        val merchant: String,
        val category: String,
        val typicalEur: Double,
        val cadence: Cadence,
        val last: LocalDate,
        val next: LocalDate,
        val payments: Int,
        /** The rhythm in days (7 / 30 / 365 for the named cadences). */
        val intervalDays: Int = 30,
        /** The amount varies between payments ([typicalEur] = their average). */
        val variable: Boolean = false,
    ) {
        /** The cost per month (weekly x 52/12, yearly / 12, DAYS by its interval). */
        val monthlyEur: Double
            get() = when (cadence) {
                Cadence.WEEKLY -> typicalEur * 52.0 / 12.0
                Cadence.MONTHLY -> typicalEur
                Cadence.YEARLY -> typicalEur / 12.0
                Cadence.DAYS -> typicalEur * 30.4375 / intervalDays.coerceAtLeast(1)
            }
    }

    data class BudgetStatus(
        val id: String,
        val category: String,
        val limitEur: Double,
        val spentEur: Double,
        val percent: Double,
        /** The part of [spentEur] paid from the bank account (the rest by card). */
        val bankEur: Double,
    ) {
        /**
         * The card and bank parts to name under the budget: null without a
         * bank part (card only, as before bank imports); card null when the
         * bank paid it all.
         */
        fun splitParts(): Pair<Double?, Double>? {
            if (bankEur < 0.005) return null
            val card = spentEur - bankEur
            return (if (card >= 0.005) card else null) to bankEur
        }
    }

    /**
     * The month list (newest first) and the month to open on: the newest
     * one with data. The current month stays reachable for its budgets,
     * but an export that ends earlier must not open on an empty month.
     */
    fun months(withData: List<YearMonth>, now: YearMonth): Pair<List<YearMonth>, Int> {
        val months = (withData + now).distinct().sortedDescending()
        val open = withData.maxOrNull()?.let { months.indexOf(it) } ?: 0
        return months to open
    }

    /** [months] with the month to show: the [picked] one while it is in the list, else the one to open on. */
    fun openMonth(withData: List<YearMonth>, now: YearMonth, picked: YearMonth?): Pair<List<YearMonth>, Int> {
        val (all, open) = months(withData, now)
        val kept = all.indexOf(picked)
        return all to if (kept >= 0) kept else open
    }

    /** [months] (newest first) with [month] in it, and its index: a month of the history may have no data of its own. */
    fun showMonth(months: List<YearMonth>, month: YearMonth): Pair<List<YearMonth>, Int> {
        val all = if (month in months) months else (months + month).sortedDescending()
        return all to all.indexOf(month)
    }

    /**
     * The Overview's card-spending glance: [month]'s total, the change vs
     * the month before (null when that month has no payments) and the
     * category with the most spent (null = nothing spent).
     */
    data class MonthGlance(
        val month: YearMonth,
        val totalEur: Double,
        val deltaEur: Double?,
        val topCategory: String?,
        /** The month's data stops before its end: compared with the same days of the month before. */
        val partial: Boolean = false,
    )

    /**
     * The day of [month] its data reaches, when that is not (nearly) its end;
     * null = a whole month. [days] = the spending days (`SPENDDAYS`).
     */
    fun partialUntil(month: YearMonth, days: List<Pair<LocalDate, Double>>, today: LocalDate): Int? {
        val last = days.filter { it.first.yearMonth == month }.maxOfOrNull { it.first.day } ?: return null
        val length = month.numberOfDays
        return if (today.yearMonth > month && last >= length - 3) null else last.takeIf { it < length }
    }

    /** `DAY;<date>;<eur>` lines. */
    fun parseDays(lines: List<String>): List<Pair<LocalDate, Double>> = lines.mapNotNull { line ->
        val f = line.split(';')
        if (f.size != 3 || f[0] != "DAY") return@mapNotNull null
        val day = runCatching { LocalDate.parse(f[1]) }.getOrNull() ?: return@mapNotNull null
        day to (f[2].finite() ?: return@mapNotNull null)
    }

    fun glance(
        month: YearMonth,
        current: List<CategorySpend>,
        previous: List<CategorySpend>,
        days: List<Pair<LocalDate, Double>> = emptyList(),
        today: LocalDate? = null,
    ): MonthGlance {
        val total = current.sumOf { it.eur }
        val until = today?.let { partialUntil(month, days, it) }
        val monthBefore = month.minusMonths(1)
        val before = if (until == null) previous.sumOf { it.eur }
        else days.filter { it.first.yearMonth == monthBefore && it.first.day <= until }.sumOf { it.second }
        return MonthGlance(
            month = month,
            totalEur = total,
            deltaEur = if (previous.any { it.payments > 0 }) total - before else null,
            topCategory = current.filter { it.eur > 0.0 }.maxByOrNull { it.eur }?.category,
            partial = until != null,
        )
    }

    /** The categories to list: those with spending or a budget ([limited]), the largest first. */
    fun listed(spent: List<CategorySpend>, limited: Set<String>): List<String> {
        val eur = spent.associate { it.category to it.eur }
        return CATEGORIES.filter { it in eur || it in limited }.sortedByDescending { eur[it] ?: 0.0 }
    }

    fun parseCategory(line: String): CategorySpend? {
        val f = LiabilityLine.splitLine(line)
        if (f.size != 4 || f[0] != "CAT" || f[1] !in CATEGORIES) return null
        return CategorySpend(f[1], f[2].finite() ?: return null, f[3].toIntOrNull() ?: return null)
    }

    fun parseMerchant(line: String): MerchantSpend? {
        val f = LiabilityLine.splitLine(line)
        if (f.size != 6 || f[0] != "MER" || f[2] !in CATEGORIES) return null
        return MerchantSpend(
            merchant = f[1],
            category = f[2],
            eur = f[3].finite() ?: return null,
            payments = f[4].toIntOrNull() ?: return null,
            overridden = f[5] == "1",
        )
    }

    /** A `MERGES` line: `MRG;<id>;<from>;<group>`. */
    fun parseMerge(line: String): Merge? {
        val f = LiabilityLine.splitLine(line)
        if (f.size != 4 || f[0] != "MRG" || f[1].isEmpty()) return null
        return Merge(f[1], f[2], f[3])
    }

    fun parseRecurring(line: String): Recurring? {
        val f = LiabilityLine.splitLine(line)
        if ((f.size != 8 && f.size != 10) || f[0] != "REC" || f[2] !in CATEGORIES) return null
        val cadence = Cadence.entries.firstOrNull { it.name == f[4] } ?: return null
        return try {
            Recurring(
                merchant = f[1],
                category = f[2],
                typicalEur = f[3].finite() ?: return null,
                cadence = cadence,
                last = LocalDate.parse(f[5]),
                next = LocalDate.parse(f[6]),
                payments = f[7].toIntOrNull() ?: return null,
                intervalDays = if (f.size == 10) f[8].toIntOrNull() ?: return null else 30,
                variable = f.size == 10 && f[9] == "1",
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    fun parseBudget(line: String): BudgetStatus? {
        val f = LiabilityLine.splitLine(line)
        if (f.size != 7 || f[0] != "BUD" || f[2] !in CATEGORIES) return null
        return BudgetStatus(
            id = f[1],
            category = f[2],
            limitEur = f[3].finite() ?: return null,
            spentEur = f[4].finite() ?: return null,
            percent = f[5].finite() ?: return null,
            bankEur = f[6].finite() ?: return null,
        )
    }

    /** Net spend per month, oldest first, and the category's monthly budget (null = none / all categories). */
    data class SpendHistory(val months: List<Pair<YearMonth, Double>>, val limitEur: Double?) {
        /** Per complete month ([thisMonth] still runs); null = there is none yet. */
        fun average(thisMonth: YearMonth): Double? =
            months.filter { it.first != thisMonth }.takeIf { it.isNotEmpty() }?.let { full -> full.sumOf { it.second } / full.size }
    }

    /** The id of [category]'s budget: a category has one, a new entry would count next to it. */
    fun budgetIdFor(category: String, budgets: List<BudgetStatus>): String? = budgets.lastOrNull { it.category == category }?.id

    /** The `HISTORY;<category>|ALL` lines: `HIS;<YYYY-MM>;<eur>` per month, then an optional `LIM;<limit>`. */
    fun parseHistory(lines: List<String>): SpendHistory {
        val months = ArrayList<Pair<YearMonth, Double>>()
        var limit: Double? = null
        for (line in lines) {
            val f = LiabilityLine.splitLine(line)
            when {
                f.size == 3 && f[0] == "HIS" -> {
                    val month = try { YearMonth.parse(f[1]) } catch (e: IllegalArgumentException) { null }
                    val eur = f[2].finite()
                    if (month != null && eur != null) months.add(month to eur)
                }
                f.size == 2 && f[0] == "LIM" -> limit = f[1].finite()?.takeIf { it > 0.0 }
            }
        }
        return SpendHistory(months, limit)
    }

    /** The query for the category entries behind [merchant] (its shown name, which follows the newest payment). */
    fun overridesQuery(merchant: String): String = "OVERRIDES;" + LiabilityLine.escapeField(merchant)

    /** The ids of the `OVR;<id>` lines. */
    fun parseOverrideIds(lines: List<String>): List<String> =
        lines.mapNotNull { line -> LiabilityLine.splitLine(line).takeIf { it.size == 2 && it[0] == "OVR" }?.get(1) }

    /** `CM;<id>;<merchant>;<category>` - one override per merchant (the core replaces an older one). */
    fun overrideLine(id: String, merchant: String, category: String): String =
        "$KIND_OVERRIDE;$id;${LiabilityLine.escapeField(merchant)};$category"

    /**
     * `MA;<id>;<from>;<to>` - both merchants' payments count as one
     * merchant (the core shows the newer name and refuses two names that
     * are already one group).
     */
    fun mergeLine(id: String, from: String, to: String): String =
        "$KIND_MERGE;$id;${LiabilityLine.escapeField(from)};${LiabilityLine.escapeField(to)}"

    /** The merge partners [merchant] can join: the other merchants matching [search] (case-insensitive). */
    fun mergeCandidates(merchant: String, all: List<String>, search: String): List<String> =
        all.distinct().filter { it != merchant && it.contains(search.trim(), ignoreCase = true) }

    /**
     * `BG;<id>;<category>;<limitEur>` from the dialog input; null = not a
     * positive amount (decimal comma accepted).
     */
    fun budgetLine(id: String, category: String, limit: String): String? {
        val value = TypedNumber.parse(limit) ?: return null
        if (!value.isFinite() || value <= 0.0 || category !in CATEGORIES) return null
        return "$KIND_BUDGET;$id;$category;${LiabilityLine.formatDecimal(value)}"
    }

    private fun String.finite(): Double? = toDoubleOrNull()?.takeIf { it.isFinite() }
}
