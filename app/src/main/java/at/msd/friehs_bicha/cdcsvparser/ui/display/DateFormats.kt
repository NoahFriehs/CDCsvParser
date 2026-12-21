package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.util.DateStyle
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.MonthStyle
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The on-screen date styles, all localized: a day ("Mar 20, 2026" /
 * "20.03.2026"), a day with time, and the compact month of a chart axis.
 * Storage and file-name patterns are not display formats and stay where
 * they are. [localeTag] null = the device locale.
 */
object DateFormats {

    fun day(date: LocalDate, localeTag: String? = null): String =
        Fmt.date(date.toKotlinLocalDate(), DateStyle.MEDIUM, localeTag)

    /** A short day ("3/20/26" / "20.03.26"): chart axes and range labels. */
    fun shortDay(date: LocalDate, localeTag: String? = null): String =
        Fmt.date(date.toKotlinLocalDate(), DateStyle.SHORT, localeTag)

    fun dayTime(dateTime: LocalDateTime, localeTag: String? = null): String =
        Fmt.dateTime(dateTime.toKotlinLocalDateTime(), localeTag)

    /** A transaction row's month header ("March 2026" / "März 2026"). */
    fun month(month: YearMonth, localeTag: String? = null): String =
        Fmt.yearMonth(kotlinx.datetime.YearMonth(month.year, month.monthValue), MonthStyle.LONG, localeTag)

    /** A chart axis month ("Mar 26"). */
    fun axisMonth(month: YearMonth, localeTag: String? = null): String =
        Fmt.yearMonth(kotlinx.datetime.YearMonth(month.year, month.monthValue), MonthStyle.AXIS, localeTag)
}
