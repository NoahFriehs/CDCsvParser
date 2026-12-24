package at.msd.friehs_bicha.cdcsvparser.widget

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import kotlinx.datetime.toJavaYearMonth
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/**
 * What the "this month" widget shows: the month's spending (card + bank,
 * the Spending screen's figure), the budgets' state and the saving so far,
 * as the app last read them from the core. The widget renders this file
 * only. No Android imports on purpose (JVM-tested).
 *
 * @property month the month the figures belong to ("YYYY-MM")
 * @property spentEur the month's net spend over every category
 * @property budgetLimitEur the budgets' limits summed; null = no budget
 * @property budgetSpentEur the spend in the budgeted categories
 * @property tight the budgets with the least left (over budget first), at most [TIGHT]
 * @property savedEur income less everything spent and invested; null = the
 *   month lies outside the bank data (unknown, not 0)
 */
@Serializable
data class MonthSnapshot(
    val month: String,
    val spentEur: Double,
    val budgetLimitEur: Double? = null,
    val budgetSpentEur: Double = 0.0,
    val tight: List<Tight> = emptyList(),
    val savedEur: Double? = null,
    val writtenAtMs: Long,
    val currency: String = "EUR",
    val perEur: Double = 1.0,
) {
    /** One budget's room: [leftEur] < 0 = over by that much. */
    @Serializable
    data class Tight(val category: String, val leftEur: Double)

    /** The budgets' share used, 0..n (1 = all spent); null without budgets. */
    val budgetShare: Double?
        get() = budgetLimitEur?.takeIf { it > 0.0 }?.let { budgetSpentEur / it }

    /** Written in an earlier month, or over a day ago: the widget shows its time as a warning. */
    fun isStale(nowMs: Long, zone: ZoneId): Boolean =
        nowMs - writtenAtMs > WidgetSnapshot.STALE_MS ||
            YearMonth.from(Instant.ofEpochMilli(nowMs).atZone(zone)).toString() != month

    fun sameFigures(other: MonthSnapshot?): Boolean =
        other != null && copy(writtenAtMs = 0L) == other.copy(writtenAtMs = 0L)

    /**
     * This read replaces [prev] on disk: new figures, or the same ones after
     * [REWRITE_MS] (the time shows the widget is current, not stale).
     */
    fun needsWrite(prev: MonthSnapshot?): Boolean =
        prev == null || !sameFigures(prev) || writtenAtMs - prev.writtenAtMs >= REWRITE_MS

    /** [eur] in the display currency, masked in privacy mode. */
    fun amountText(eur: Double, privacy: Boolean, locale: Locale): String {
        if (privacy) return Privacy.MASK
        // Rounded before formatting: the pattern writes -0.3 as "-0".
        val shown = Math.rint(eur * perEur) + 0.0
        val df = DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(locale))
        return df.format(shown) + " " + DisplayCurrency.symbolOf(currency)
    }

    companion object {
        const val FILE_NAME = "widget_month.json"
        const val TIGHT = 3

        /** The same figures are rewritten (new time) at most this often. */
        const val REWRITE_MS = 15 * 60_000L

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * The snapshot of [month] from the core's views of it: its category
         * spend (`SPEND`), its budgets (`BUDGETS`) and its flows month
         * (`FLOWS` FM; null or outside the bank data = saving unknown).
         */
        fun of(
            month: YearMonth,
            categories: List<SpendingLines.CategorySpend>,
            budgets: List<SpendingLines.BudgetStatus>,
            flows: FlowLines.Month?,
            nowMs: Long,
            currency: String,
            perEur: Double,
        ): MonthSnapshot = MonthSnapshot(
            month = month.toString(),
            spentEur = categories.sumOf { it.eur },
            budgetLimitEur = budgets.takeIf { it.isNotEmpty() }?.sumOf { it.limitEur },
            budgetSpentEur = budgets.sumOf { it.spentEur },
            tight = budgets
                .map { Tight(it.category, it.limitEur - it.spentEur) }
                .sortedBy { it.leftEur }
                .take(TIGHT),
            savedEur = flows?.takeIf { it.bank && it.month.toJavaYearMonth() == month }?.saveEur,
            writtenAtMs = nowMs,
            currency = currency,
            perEur = perEur,
        )

        fun encode(snapshot: MonthSnapshot): String = json.encodeToString(serializer(), snapshot)

        /** null = no or unreadable file (the widget then shows its empty state). */
        fun decode(text: String): MonthSnapshot? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.spentEur.isFinite() && it.perEur > 0.0 }
    }
}
