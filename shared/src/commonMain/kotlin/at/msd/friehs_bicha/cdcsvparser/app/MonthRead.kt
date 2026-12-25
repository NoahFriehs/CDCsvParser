package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.YearMonth

/**
 * A value read for one [month]; [value] null = read, and unknown for it. A
 * screen that steps through months keeps the last read until the next one
 * is in, but never shows it under another month.
 */
data class MonthRead<out T>(val month: YearMonth, val value: T?)

/** The value read for [month]; null = none yet, or unknown. */
fun <T> MonthRead<T>?.of(month: YearMonth): T? = this?.takeIf { it.month == month }?.value
