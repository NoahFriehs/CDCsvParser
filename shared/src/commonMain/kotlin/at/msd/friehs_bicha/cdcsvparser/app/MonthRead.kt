package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.YearMonth

/**
 * A value read for one [month]; [value] null = read, and unknown for it. A
 * screen that steps through months keeps the last read while the core is
 * busy, but never shows it under another month.
 */
data class MonthRead<out T>(val month: YearMonth, val value: T?) {
    companion object {
        /** What to hold for [month] after a [fresh] read (null = the core was busy). */
        fun <T> next(held: MonthRead<T>?, month: YearMonth, fresh: MonthRead<T>?): MonthRead<T>? =
            fresh ?: held?.takeIf { it.month == month }
    }
}

/** The value read for [month]; null = none yet, or unknown. */
fun <T> MonthRead<T>?.of(month: YearMonth): T? = this?.takeIf { it.month == month }?.value
