package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlinx.datetime.yearMonth

// The calendar math the app does, over kotlinx-datetime. Month and year
// steps clamp the day to the target month's end (Jan 31 + 1 month = Feb 28/29).

/** The wall clock in epoch milliseconds. */
fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/** The device's zone as it is now: the user can travel while the app runs. */
val deviceTimeZone: TimeZone get() = TimeZoneContext.System.currentTimeZone()

/**
 * The moment of a wall-clock time on this device. In the hour a clock change
 * skips it moves on by that hour, in the hour that comes twice it is the first one.
 */
fun LocalDateTime.onThisDevice(): Instant = toInstant(deviceTimeZone, TransitionHandler.USE_OFFSET_BEFORE)

/** Today in the device's time zone. */
fun LocalDate.Companion.now(): LocalDate = Clock.System.todayIn(deviceTimeZone)

/** The current month in the device's time zone. */
fun YearMonth.Companion.now(): YearMonth = LocalDate.now().yearMonth

/** [epochMs] on the device's wall clock. */
fun localDateTimeOf(epochMs: Long): LocalDateTime =
    Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(deviceTimeZone)

/** The device's wall clock now. */
fun LocalDateTime.Companion.now(): LocalDateTime =
    Clock.System.now().toLocalDateTime(deviceTimeZone)

fun LocalDate.plusDays(days: Long): LocalDate = plus(days, DateTimeUnit.DAY)
fun LocalDate.plusDays(days: Int): LocalDate = plusDays(days.toLong())
fun LocalDate.minusDays(days: Long): LocalDate = plusDays(-days)
fun LocalDate.minusDays(days: Int): LocalDate = plusDays(-days.toLong())
fun LocalDate.plusWeeks(weeks: Long): LocalDate = plusDays(weeks * 7)
fun LocalDate.minusWeeks(weeks: Long): LocalDate = plusDays(-weeks * 7)
fun LocalDate.plusMonths(months: Long): LocalDate = plus(months, DateTimeUnit.MONTH)
fun LocalDate.plusMonths(months: Int): LocalDate = plusMonths(months.toLong())
fun LocalDate.minusMonths(months: Long): LocalDate = plusMonths(-months)
fun LocalDate.minusMonths(months: Int): LocalDate = plusMonths(-months.toLong())
fun LocalDate.plusYears(years: Long): LocalDate = plus(years, DateTimeUnit.YEAR)
fun LocalDate.plusYears(years: Int): LocalDate = plusYears(years.toLong())
fun LocalDate.minusYears(years: Long): LocalDate = plusYears(-years)
fun LocalDate.minusYears(years: Int): LocalDate = plusYears(-years.toLong())

fun YearMonth.plusMonths(months: Long): YearMonth = plus(months, DateTimeUnit.MONTH)
fun YearMonth.plusMonths(months: Int): YearMonth = plusMonths(months.toLong())
fun YearMonth.minusMonths(months: Long): YearMonth = plusMonths(-months)
fun YearMonth.minusMonths(months: Int): YearMonth = plusMonths(-months.toLong())
fun YearMonth.plusYears(years: Long): YearMonth = plus(years, DateTimeUnit.YEAR)
fun YearMonth.plusYears(years: Int): YearMonth = plusYears(years.toLong())
fun YearMonth.minusYears(years: Long): YearMonth = plusYears(-years)
fun YearMonth.minusYears(years: Int): YearMonth = plusYears(-years.toLong())

/** The day's month length (28..31). */
fun LocalDate.lengthOfMonth(): Int = yearMonth.numberOfDays

/** The same month on [day]; throws for a day the month lacks. */
fun LocalDate.withDayOfMonth(day: Int): LocalDate = LocalDate(year, month, day)

/** January 1st of the day's year. */
fun LocalDate.startOfYear(): LocalDate = LocalDate(year, 1, 1)

/** The wall clock [seconds] later, with no time zone (no DST gap or overlap). */
fun LocalDateTime.plusSeconds(seconds: Long): LocalDateTime =
    toInstant(TimeZone.UTC).plus(seconds.seconds).toLocalDateTime(TimeZone.UTC)
