package at.msd.friehs_bicha.cdcsvparser.ui.display

import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

/**
 * The on-screen date styles, all localized: a day ("Mar 20, 2026" /
 * "20.03.2026"), a day with time, and the compact month of a chart axis.
 * Storage and file-name patterns are not display formats and stay where
 * they are.
 */
object DateFormats {

    fun day(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        // Android's java.time has no 2-arg ofLocalizedDate(style, locale).
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)

    /** A short day ("3/20/26" / "20.03.26"): chart axes and range labels. */
    fun shortDay(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(date)

    fun dayTime(dateTime: LocalDateTime, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale).format(dateTime)

    /** The same style for a legacy [Date] (the transaction rows, the import history). */
    fun dayTime(date: Date, locale: Locale = Locale.getDefault()): String = dayTimeFormat(locale).format(date)

    fun dayTimeFormat(locale: Locale = Locale.getDefault()): DateFormat =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)

    /** A chart axis month ("Mar 26"). */
    fun axisMonth(locale: Locale = Locale.getDefault()): DateTimeFormatter =
        DateTimeFormatter.ofPattern("MMM yy", locale)
}
