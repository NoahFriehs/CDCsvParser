package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlin.time.Instant
import platform.Foundation.ISOCountryCodes
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleCountryCode
import platform.Foundation.NSLocaleDecimalSeparator
import platform.Foundation.NSLocaleGroupingSeparator
import platform.Foundation.NSLocaleLanguageCode
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterPercentStyle
import platform.Foundation.NSTimeZone
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localeIdentifier
import platform.Foundation.timeZoneForSecondsFromGMT

/**
 * [PlatformFmt] on iOS: numbers are written by [NumberText] with the
 * locale's characters (the same digits as on Android), dates and names come
 * from Foundation.
 */
object IosFmt : PlatformFmt {

    private fun locale(tag: String?): NSLocale = when (tag) {
        null -> NSLocale.currentLocale
        Fmt.ROOT -> NSLocale("en_US_POSIX")
        else -> NSLocale(tag)
    }

    private fun NSLocale.text(key: String?): String? = (objectForKey(key) as? String)?.ifEmpty { null }

    // Formatters are slow to build and safe to share between threads once set
    // up; the key carries the locale, so a language switch gets new ones.
    private val symbolCache = ConcurrentMap<String, NumberSymbols>()
    private val dateFormatters = ConcurrentMap<Pair<String, String>, NSDateFormatter>()

    private fun symbols(tag: String?): NumberSymbols {
        if (tag == Fmt.ROOT) return NumberSymbols.ROOT
        val locale = locale(tag)
        return symbolCache.getOrPut(locale.localeIdentifier) {
            val percent = NSNumberFormatter().apply {
                this.locale = locale
                numberStyle = NSNumberFormatterPercentStyle
            }
            val grouping = locale.text(NSLocaleGroupingSeparator) ?: ","
            // Some German regions group with a space; the app writes a dot in German.
            val german = locale.text(NSLocaleLanguageCode) == "de"
            NumberSymbols(
                decimal = locale.text(NSLocaleDecimalSeparator) ?: ".",
                grouping = if (german && grouping.isBlank()) "." else grouping,
                percentPrefix = percent.positivePrefix,
                percentSuffix = percent.positiveSuffix,
            )
        }
    }

    override fun languageTag(): String {
        val locale = NSLocale.currentLocale
        return listOfNotNull(locale.text(NSLocaleLanguageCode), locale.text(NSLocaleCountryCode)).joinToString("-")
    }

    override fun language(): String = NSLocale.currentLocale.text(NSLocaleLanguageCode).orEmpty()

    override fun displayLanguageEnglish(): String =
        NSLocale(Fmt.ENGLISH).displayNameForKey(NSLocaleLanguageCode, language()) ?: language()

    override fun fixed(value: Double, decimals: Int, localeTag: String?): String =
        NumberText.fixed(value, decimals, symbols(localeTag))

    override fun significant(value: Double, digits: Int): String = NumberText.significant(value, digits)

    override fun number(value: Double, minDecimals: Int, maxDecimals: Int, grouping: Boolean, localeTag: String?): String =
        NumberText.number(value, minDecimals, maxDecimals, grouping, symbols(localeTag))

    override fun parseNumber(text: String, localeTag: String?): Double? = NumberText.parse(text, symbols(localeTag))

    override fun percent(fraction: Double, maxDecimals: Int, localeTag: String?): String =
        NumberText.percent(fraction, maxDecimals, symbols(localeTag))

    /** Days and times are formatted as UTC in the Gregorian calendar, whatever the device is set to. */
    private fun format(key: String, localeTag: String?, instant: Instant, setUp: NSDateFormatter.() -> Unit): String {
        val locale = locale(localeTag)
        val formatter = dateFormatters.getOrPut(key to locale.localeIdentifier) {
            NSDateFormatter().apply {
                this.locale = locale
                calendar = NSCalendar(NSCalendarIdentifierGregorian!!)
                timeZone = NSTimeZone.timeZoneForSecondsFromGMT(0)
                setUp()
            }
        }
        return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(instant.epochSeconds.toDouble()))
            // iOS 17 writes a narrow space before AM / PM.
            .replace('\u202F', ' ')
    }

    override fun date(date: LocalDate, style: DateStyle, localeTag: String?): String =
        format("date-$style", localeTag, date.atStartOfDayIn(TimeZone.UTC)) {
            dateStyle = when (style) {
                DateStyle.MEDIUM -> NSDateFormatterMediumStyle
                DateStyle.SHORT -> NSDateFormatterShortStyle
            }
            timeStyle = NSDateFormatterNoStyle
        }

    // Joined here: iOS writes "Feb 8, 2024 at 6:19 PM".
    override fun dateTime(dateTime: LocalDateTime, localeTag: String?): String =
        date(dateTime.date, DateStyle.MEDIUM, localeTag) + ", " +
            format("time", localeTag, dateTime.toInstant(TimeZone.UTC)) {
                dateStyle = NSDateFormatterNoStyle
                timeStyle = NSDateFormatterShortStyle
            }

    private fun month(pattern: String, year: Int, month: Int, localeTag: String?): String =
        format(pattern, localeTag, LocalDate(year, month, 1).atStartOfDayIn(TimeZone.UTC)) { dateFormat = pattern }

    override fun yearMonth(month: YearMonth, style: MonthStyle, localeTag: String?): String {
        val pattern = when (style) {
            MonthStyle.LONG -> "MMMM yyyy"
            MonthStyle.STANDALONE -> "LLLL yyyy"
            MonthStyle.AXIS -> "MMM yy"
        }
        return month(pattern, month.year, month.month.ordinal + 1, localeTag)
    }

    override fun monthName(month: Int, localeTag: String?): String = month("MMMM", 2024, month, localeTag)

    override fun isoCountries(): List<String> = countries

    private val countries: List<String> by lazy { NSLocale.ISOCountryCodes.filterIsInstance<String>() }

    override fun countryName(region: String, localeTag: String?): String? =
        if (region !in countries) null else locale(localeTag).displayNameForKey(NSLocaleCountryCode, region)
}
