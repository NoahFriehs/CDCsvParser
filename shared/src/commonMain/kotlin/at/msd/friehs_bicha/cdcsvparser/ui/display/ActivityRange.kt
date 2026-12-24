package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.minusYears
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusMonths
import at.msd.friehs_bicha.cdcsvparser.util.plusYears
import at.msd.friehs_bicha.cdcsvparser.util.startOfYear
import at.msd.friehs_bicha.cdcsvparser.util.withDayOfMonth
import kotlin.math.abs
import kotlinx.datetime.LocalDate

/** The time spans the Activity list offers. */
enum class RangePreset { THIS_MONTH, LAST_MONTH, THIS_YEAR, LAST_YEAR, LAST_12_MONTHS, CUSTOM }

/** The days [from]..[to], both included, and the choice that gave them. */
data class ActivityRange(val preset: RangePreset, val from: LocalDate, val to: LocalDate) {
    /** A row without a date is in no span. */
    operator fun contains(day: LocalDate?): Boolean = day != null && day in from..to

    companion object {
        /** [preset] as of [today]; CUSTOM has days of its own ([custom]). */
        fun of(preset: RangePreset, today: LocalDate): ActivityRange {
            val month = today.withDayOfMonth(1)
            val year = today.startOfYear()
            return when (preset) {
                RangePreset.THIS_MONTH -> ActivityRange(preset, month, month.plusMonths(1).minusDays(1))
                RangePreset.LAST_MONTH -> ActivityRange(preset, month.minusMonths(1), month.minusDays(1))
                RangePreset.THIS_YEAR -> ActivityRange(preset, year, year.plusYears(1).minusDays(1))
                RangePreset.LAST_YEAR -> ActivityRange(preset, year.minusYears(1), year.minusDays(1))
                RangePreset.LAST_12_MONTHS, RangePreset.CUSTOM ->
                    ActivityRange(preset, today.minusMonths(12).plusDays(1), today)
            }
        }

        /** The days in either order. */
        fun custom(a: LocalDate, b: LocalDate) = ActivityRange(RangePreset.CUSTOM, minOf(a, b), maxOf(a, b))
    }
}

/** How the Activity list is sorted; amounts by their EUR value without the sign. */
enum class ActivityOrder {
    NEWEST, OLDEST, LARGEST, SMALLEST;

    val byDate: Boolean get() = this == NEWEST || this == OLDEST

    /** [rows] come newest first; a row without a known value stands last in either amount order. */
    fun sort(rows: List<TransactionRow>): List<TransactionRow> = when (this) {
        NEWEST -> rows
        OLDEST -> rows.asReversed().toList()
        LARGEST, SMALLEST -> {
            val (unknown, known) = rows.partition { it.nativeAmount == UNKNOWN_VALUE }
            val sorted = if (this == LARGEST) known.sortedByDescending { abs(it.nativeSigned) } else known.sortedBy { abs(it.nativeSigned) }
            sorted + unknown
        }
    }
}
