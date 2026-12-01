package at.msd.friehs_bicha.cdcsvparser.app

import java.time.YearMonth
import java.util.Locale

/** Where a FIRE input comes from: the app's own data, the user, or nowhere. */
enum class FireSource { AUTO, MANUAL, NONE }

/**
 * The FIRE inputs as the core's `FI` sheet line (the core validates and
 * persists it; this mirror builds it for the editor and reads it back).
 * A null override = the automatic figure; a null age = no Coast FIRE.
 * Line: `FI;<swrPct>;<expensesMonthly|->;<savingsMonthly|->;<realReturnPct>;<volatilityPct>;<birthYear|->;<retireAge|->`
 */
data class FireSettings(
    val swrPct: Double = 4.0,
    val expensesMonthly: Double? = null,
    val savingsMonthly: Double? = null,
    val realReturnPct: Double = 5.0,
    val volatilityPct: Double = 15.0,
    val birthYear: Int? = null,
    val retireAge: Int? = null,
) {
    fun toLine(): String = listOf(
        KIND,
        number(swrPct),
        expensesMonthly?.let(::number) ?: "-",
        savingsMonthly?.let(::number) ?: "-",
        number(realReturnPct),
        number(volatilityPct),
        birthYear?.toString() ?: "-",
        retireAge?.toString() ?: "-",
    ).joinToString(";")

    companion object {
        const val KIND = "FI"

        fun parse(line: String): FireSettings? {
            val f = line.split(';')
            if (f.size != 8 || f[0] != KIND) return null
            fun opt(s: String): Double? = if (s == "-") null else s.toDoubleOrNull()
            return FireSettings(
                swrPct = f[1].toDoubleOrNull() ?: return null,
                expensesMonthly = opt(f[2]).also { if (it == null && f[2] != "-") return null },
                savingsMonthly = opt(f[3]).also { if (it == null && f[3] != "-") return null },
                realReturnPct = f[4].toDoubleOrNull() ?: return null,
                volatilityPct = f[5].toDoubleOrNull() ?: return null,
                birthYear = if (f[6] == "-") null else f[6].toIntOrNull() ?: return null,
                retireAge = if (f[7] == "-") null else f[7].toIntOrNull() ?: return null,
            )
        }

        // Plain dot decimals: the core parses the line with the C locale.
        private fun number(v: Double): String =
            if (v == Math.rint(v) && kotlin.math.abs(v) < 1e15) v.toLong().toString() else String.format(Locale.ROOT, "%.6f", v).trimEnd('0')
    }
}

/**
 * The core's FIRE query result (`FIRE;<series>`), parsed thin: the math is
 * core-side, the screen only shows it.
 */
data class FireOverview(
    val settings: FireSettings,
    val investableEur: Double,
    /** Yearly expenses; null = none known (no FIRE number). */
    val expensesYearEur: Double?,
    val expensesSource: FireSource,
    /** How many months the automatic expenses cover (≤ 12). */
    val expenseMonths: Int,
    val fireNumberEur: Double?,
    /** investable / FIRE number, unclamped; null without a FIRE number. */
    val progress: Double?,
    val savingsMonthEur: Double?,
    val savingsSource: FireSource,
    /** Months until the FIRE number; null = not within 100 years (or no number). */
    val months: Int?,
    val fireMonth: YearMonth?,
    val coast: Coast?,
    val projection: List<ProjectionYear>,
    val history: List<Pair<YearMonth, Double>>,
) {
    /** [monthlyNeededEur] = the monthly saving that reaches the FIRE number by [retireAge]; null = that age has passed. */
    data class Coast(
        val age: Int,
        val retireAge: Int,
        val numberEur: Double,
        val reached: Boolean,
        val monthlyNeededEur: Double?,
    )

    data class ProjectionYear(
        val year: Int,
        val deterministicEur: Double,
        val p10Eur: Double,
        val p50Eur: Double,
        val p90Eur: Double,
        /** Share of the simulated paths at the FIRE number by then; null without one. */
        val probability: Double?,
    )

    /** The probability of reaching FIRE within [years]; null beyond the projection. */
    fun probabilityWithin(years: Int): Double? = projection.firstOrNull { it.year == years }?.probability

    companion object {
        /** null = the core returned no FN line (no live core). */
        fun parse(lines: List<String>): FireOverview? {
            val settings = lines.firstOrNull { it.startsWith("FI;") }?.let { FireSettings.parse(it) } ?: return null
            val fn = lines.firstOrNull { it.startsWith("FN;") }?.split(';') ?: return null
            if (fn.size != 11) return null
            fun opt(s: String) = if (s == "-") null else s.toDoubleOrNull()
            fun source(s: String) = runCatching { FireSource.valueOf(s) }.getOrDefault(FireSource.NONE)
            val coast = lines.firstOrNull { it.startsWith("CO;") }?.split(';')?.takeIf { it.size == 6 }?.let {
                val age = it[1].toIntOrNull()
                val retire = it[2].toIntOrNull()
                val number = it[3].toDoubleOrNull()
                if (age == null || retire == null || number == null) null else Coast(age, retire, number, it[4] == "1", opt(it[5]))
            }
            val projection = lines.filter { it.startsWith("PJ;") }.mapNotNull { line ->
                val f = line.split(';')
                if (f.size != 7) return@mapNotNull null
                ProjectionYear(
                    year = f[1].toIntOrNull() ?: return@mapNotNull null,
                    deterministicEur = f[2].toDoubleOrNull() ?: return@mapNotNull null,
                    p10Eur = f[3].toDoubleOrNull() ?: return@mapNotNull null,
                    p50Eur = f[4].toDoubleOrNull() ?: return@mapNotNull null,
                    p90Eur = f[5].toDoubleOrNull() ?: return@mapNotNull null,
                    probability = opt(f[6]),
                )
            }
            val history = lines.filter { it.startsWith("AH;") }.mapNotNull { line ->
                val f = line.split(';')
                if (f.size != 3) return@mapNotNull null
                val month = runCatching { YearMonth.parse(f[1]) }.getOrNull() ?: return@mapNotNull null
                month to (f[2].toDoubleOrNull() ?: return@mapNotNull null)
            }
            return FireOverview(
                settings = settings,
                investableEur = fn[1].toDoubleOrNull() ?: return null,
                expensesYearEur = opt(fn[2]),
                expensesSource = source(fn[3]),
                expenseMonths = fn[4].toIntOrNull() ?: 0,
                fireNumberEur = opt(fn[5]),
                progress = opt(fn[6]),
                savingsMonthEur = opt(fn[7]),
                savingsSource = source(fn[8]),
                months = fn[9].toIntOrNull(),
                fireMonth = runCatching { YearMonth.parse(fn[10]) }.getOrNull(),
                coast = coast,
                projection = projection,
                history = history,
            )
        }
    }
}
