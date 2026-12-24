package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.Converter
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import kotlin.math.pow

/** Where a FIRE input comes from: the app's own data, the user, or nowhere. */
enum class FireSource { AUTO, MEASURED, MANUAL, NONE }

/**
 * The FIRE inputs as the core's `FI` sheet line (the core validates and
 * persists it; this mirror builds it for the editor and reads it back).
 * A null override = the automatic figure; a null age = unset. The return is
 * NOMINAL - the core subtracts [inflationPct]. Saving stops at [stopMonth],
 * or at [stopAge], or (both null) at the FIRE month.
 * Line: `FI;<swrPct>;<expensesMonthly|->;<savingsMonthly|->;<returnPct>;<volatilityPct>;<birthYear|->;<retireAge|->;
 * <inflationPct>;<pensionMonthly|->;<pensionAge|->;<endAge|->;<stop YYYY-MM|age|->[;flat]`
 * (the saving field: absent = indexed; the core writes it only for flat).
 */
data class FireSettings(
    val swrPct: Double = 4.0,
    val expensesMonthly: Double? = null,
    val savingsMonthly: Double? = null,
    val returnPct: Double = 7.1,
    val volatilityPct: Double = 15.0,
    val birthYear: Int? = null,
    val retireAge: Int? = null,
    val inflationPct: Double = 2.0,
    /** Today's euros, indexed with inflation. */
    val pensionMonthly: Double? = null,
    /** null = the pension runs from the stop of saving. */
    val pensionAge: Int? = null,
    /** null = 100 (50 years without a birth year). */
    val endAge: Int? = null,
    val stopMonth: YearMonth? = null,
    val stopAge: Int? = null,
    /** true = the saving rises with inflation; false = the same euros every month. */
    val savingsIndexed: Boolean = true,
) {
    fun toLine(): String = listOf(
        KIND,
        number(swrPct),
        expensesMonthly?.let(::number) ?: "-",
        savingsMonthly?.let(::number) ?: "-",
        number(returnPct),
        number(volatilityPct),
        birthYear?.toString() ?: "-",
        retireAge?.toString() ?: "-",
        number(inflationPct),
        pensionMonthly?.let(::number) ?: "-",
        pensionAge?.toString() ?: "-",
        endAge?.toString() ?: "-",
        stopMonth?.toString() ?: stopAge?.toString() ?: "-",
    ).joinToString(";") + if (savingsIndexed) "" else ";flat"

    companion object {
        const val KIND = "FI"

        fun parse(line: String): FireSettings? {
            val f = line.split(';')
            if ((f.size != 13 && f.size != 14) || f[0] != KIND) return null
            val indexed = when (f.getOrNull(13)) {
                null, "indexed" -> true
                "flat" -> false
                else -> return null
            }
            fun opt(s: String): Double? = if (s == "-") null else s.toDoubleOrNull()
            fun optInt(s: String): Result<Int?> =
                if (s == "-") Result.success(null) else s.toIntOrNull()?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
            val stop = f[12]
            val stopMonth = if (stop.length == 7) runCatching { YearMonth.parse(stop) }.getOrNull() ?: return null else null
            return FireSettings(
                swrPct = f[1].toDoubleOrNull() ?: return null,
                expensesMonthly = opt(f[2]).also { if (it == null && f[2] != "-") return null },
                savingsMonthly = opt(f[3]).also { if (it == null && f[3] != "-") return null },
                returnPct = f[4].toDoubleOrNull() ?: return null,
                volatilityPct = f[5].toDoubleOrNull() ?: return null,
                birthYear = optInt(f[6]).getOrElse { return null },
                retireAge = optInt(f[7]).getOrElse { return null },
                inflationPct = f[8].toDoubleOrNull() ?: return null,
                pensionMonthly = opt(f[9]).also { if (it == null && f[9] != "-") return null },
                pensionAge = optInt(f[10]).getOrElse { return null },
                endAge = optInt(f[11]).getOrElse { return null },
                stopMonth = stopMonth,
                stopAge = if (stopMonth != null) null else optInt(stop).getOrElse { return null },
                savingsIndexed = indexed,
            )
        }

        // Plain dot decimals: the core parses the line with the C locale.
        private fun number(v: Double): String = Converter.plainDecimal(v, 6)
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
    /** The first month the saving could stop (Coast FIRE); null = no ages / no FIRE number. */
    val coastDate: CoastDate? = null,
    /** The phase after the saving stops; null = no FIRE number or no start. */
    val withdrawal: Withdrawal? = null,
    /** Per year from 1 to the phase's end: saving until its start, then withdrawing ([ProjectionYear.probability] = paths above 0). */
    val phase: List<ProjectionYear> = emptyList(),
) {
    sealed interface CoastDate {
        data object Now : CoastDate
        data class At(val month: YearMonth) : CoastDate
        /** Not even when saving until the retire age. */
        data object Never : CoastDate
    }

    data class Withdrawal(
        val start: YearMonth,
        /** The first year's withdrawal (expenses minus the pension then), today's euros. */
        val withdrawYearEur: Double,
        val pensionFrom: YearMonth?,
        /** Months the pot pays in full; null = to the end. */
        val lastsMonths: Int?,
        val depletion: YearMonth?,
        /** Share of the simulated paths still above 0 at [end]. */
        val successShare: Double,
        val end: YearMonth,
    )

    /** The saving is set to stop before the FIRE month, which is computed with a saving that goes on. */
    val stopsBeforeFire: Boolean
        get() = withdrawal != null && (settings.stopMonth != null || settings.stopAge != null) &&
            (fireMonth?.let { withdrawal.start < it } == true)

    /** A money figure in the euros of [month] (null = today's). */
    data class Dated(val eur: Double, val month: YearMonth?)

    /** The screen's dated figures; null = not known. */
    data class Shown(
        val fireNumber: Dated?,
        val expensesYear: Dated?,
        val pension: Dated?,
        val withdrawYear: Dated?,
        /** The monthly saving at its last month; a flat one is the same euros in every month. */
        val savingsMonth: Dated?,
    )

    /** The dated figures in today's euros, or with [future] in the euros of their month. */
    fun shown(now: YearMonth, future: Boolean): Shown {
        // Without a month (no FIRE month, no pension start) a figure stays in today's euros.
        // Out of reach, the FIRE number is dated by the stop of the saving.
        val goal = fireMonth ?: withdrawal?.start
        fun at(eur: Double?, month: YearMonth?) = eur?.let {
            if (future && month != null) Dated(nominal(it, month, now), month) else Dated(it, null)
        }
        return Shown(
            fireNumber = at(fireNumberEur, goal),
            expensesYear = at(expensesYearEur, goal),
            pension = at(settings.pensionMonthly, withdrawal?.pensionFrom),
            withdrawYear = at(withdrawal?.withdrawYearEur, withdrawal?.start),
            savingsMonth = at(savingsMonthEur, if (settings.savingsIndexed) withdrawal?.start ?: fireMonth else null),
        )
    }

    /** [eur] in today's euros as the euros of [month] at the settings' inflation. */
    fun nominal(eur: Double, month: YearMonth, now: YearMonth): Double {
        val months = (month.year * 12L + month.month.number) - (now.year * 12L + now.month.number)
        return eur * (1.0 + settings.inflationPct / 100.0).pow(months / 12.0)
    }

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
            fun years(kind: String) = lines.filter { it.startsWith("$kind;") }.mapNotNull { line ->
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
            fun month(s: String) = runCatching { YearMonth.parse(s) }.getOrNull()
            val coastDate = lines.firstOrNull { it.startsWith("CD;") }?.split(';')?.takeIf { it.size == 2 }?.let {
                when (it[1]) {
                    "now" -> CoastDate.Now
                    "-" -> CoastDate.Never
                    else -> month(it[1])?.let { m -> CoastDate.At(m) }
                }
            }
            val withdrawal = lines.firstOrNull { it.startsWith("WD;") }?.split(';')?.takeIf { it.size == 8 }?.let {
                val start = month(it[1])
                val perYear = it[2].toDoubleOrNull()
                val success = it[6].toDoubleOrNull()
                val end = month(it[7])
                if (start == null || perYear == null || success == null || end == null) {
                    null
                } else {
                    Withdrawal(start, perYear, month(it[3]), if (it[4] == "forever") null else it[4].toIntOrNull(), month(it[5]), success, end)
                }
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
                projection = years("PJ"),
                history = history,
                coastDate = coastDate,
                withdrawal = withdrawal,
                phase = if (withdrawal != null) years("WP") else emptyList(),
            )
        }
    }
}
