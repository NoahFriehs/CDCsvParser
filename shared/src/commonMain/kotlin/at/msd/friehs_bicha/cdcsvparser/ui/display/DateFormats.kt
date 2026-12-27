package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.util.DateStyle
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.MonthStyle
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth

/**
 * The on-screen date styles, all localized: a day ("Mar 20, 2026" /
 * "20.03.2026"), a day with time, and the compact month of a chart axis.
 * Storage and file-name patterns are not display formats and stay where
 * they are. [localeTag] null = the device locale.
 */
object DateFormats {

    fun day(date: LocalDate, localeTag: String? = null): String =
        Fmt.date(date, DateStyle.MEDIUM, localeTag)

    /** A short day ("3/20/26" / "20.03.26"): chart axes and range labels. */
    fun shortDay(date: LocalDate, localeTag: String? = null): String =
        Fmt.date(date, DateStyle.SHORT, localeTag)

    /** A day without its year, in the locale's order ("21.12." / "12/21"): where the year is clear. */
    fun dayMonth(date: LocalDate, localeTag: String? = null): String {
        val short = shortDay(date, localeTag)
        LEADING_YEAR.find(short)?.let { return short.substring(it.value.length) }
        val year = TRAILING_YEAR.find(short) ?: return short
        // German writes the dot after the month too, other separators only stand between.
        return short.substring(0, year.range.first) + if (year.value.startsWith(".")) "." else ""
    }

    private val LEADING_YEAR = Regex("""^\d{4}[-/. ]+""")
    private val TRAILING_YEAR = Regex("""[-/. ]+\d{2,4}\.?$""")

    fun dayTime(dateTime: LocalDateTime, localeTag: String? = null): String =
        Fmt.dateTime(dateTime, localeTag)

    /** A transaction row's month header ("March 2026" / "März 2026"). */
    fun month(month: YearMonth, localeTag: String? = null): String =
        Fmt.yearMonth(month, MonthStyle.LONG, localeTag)

    /** A chart axis month ("Mar 26"). */
    fun axisMonth(month: YearMonth, localeTag: String? = null): String =
        Fmt.yearMonth(month, MonthStyle.AXIS, localeTag)
}
