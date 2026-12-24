package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth

/** A localized day: MEDIUM "Mar 20, 2026" / "20.03.2026", SHORT "3/20/26" / "20.03.26". */
enum class DateStyle { MEDIUM, SHORT }

/** A localized month: LONG "March 2026", STANDALONE "März 2026" (nominative), AXIS "Mar 26". */
enum class MonthStyle { LONG, STANDALONE, AXIS }

/**
 * Number, date and locale text the platform formats. Every [localeTag]
 * is a BCP-47 tag; null means the device's current locale, [Fmt.ROOT]
 * the locale-free form core lines use.
 */
interface PlatformFmt {
    fun languageTag(): String
    fun language(): String
    fun displayLanguageEnglish(): String
    fun fixed(value: Double, decimals: Int, localeTag: String?): String
    fun significant(value: Double, digits: Int): String
    fun number(value: Double, minDecimals: Int, maxDecimals: Int, grouping: Boolean, localeTag: String?): String
    fun parseNumber(text: String, localeTag: String?): Double?
    fun percent(fraction: Double, maxDecimals: Int, localeTag: String?): String
    fun date(date: LocalDate, style: DateStyle, localeTag: String?): String
    fun dateTime(dateTime: LocalDateTime, localeTag: String?): String
    fun yearMonth(month: YearMonth, style: MonthStyle, localeTag: String?): String
    fun monthName(month: Int, localeTag: String?): String
    fun isoCountries(): List<String>
    fun countryName(region: String, localeTag: String?): String?
}

/** The app's one entry to [PlatformFmt]; the formatting call sites never touch the platform APIs. */
object Fmt {
    /** The locale-free form: a dot decimal, no grouping, English names. */
    const val ROOT = "und"

    /** English, for names that must not follow the device (country lookups). */
    const val ENGLISH = "en"

    private val platform: PlatformFmt = platformFmt

    /** The device locale as a BCP-47 tag. */
    fun languageTag(): String = platform.languageTag()

    fun isGerman(): Boolean = platform.language() == "de"

    /** Numbers are written with a decimal comma (not in every German region: Switzerland uses the dot). */
    fun decimalComma(): Boolean = ',' in number(1.5, 1, 1, grouping = false)

    /** The device language's English name ("German"), for an LLM prompt. */
    fun displayLanguageEnglish(): String = platform.displayLanguageEnglish()

    /** `%.Nf`: [decimals] fixed decimals, half-up, no grouping. */
    fun fixed(value: Double, decimals: Int, localeTag: String? = ROOT): String =
        platform.fixed(value, decimals, localeTag)

    /** `%+.Nf`: [fixed] with a plus on a value that is not negative. */
    fun signedFixed(value: Double, decimals: Int, localeTag: String? = ROOT): String =
        fixed(value, decimals, localeTag).let { if (it.startsWith('-')) it else "+$it" }

    /** `%.Ng` in the locale-free form: [digits] significant digits, an exponent outside 1e-4..1e[digits]. */
    fun significant(value: Double, digits: Int): String = platform.significant(value, digits)

    /** Grouped (or plain) digits with [minDecimals]..[maxDecimals] decimals, half-even. */
    fun number(
        value: Double,
        minDecimals: Int,
        maxDecimals: Int,
        grouping: Boolean = true,
        localeTag: String? = null,
    ): String = platform.number(value, minDecimals, maxDecimals, grouping, localeTag)

    /** A grouped number read back in the locale it was written in; null = no number. */
    fun parseNumber(text: String, localeTag: String? = null): Double? = platform.parseNumber(text, localeTag)

    /** A fraction as a localized percentage ("12 %", "12%"). */
    fun percent(fraction: Double, maxDecimals: Int = 0, localeTag: String? = null): String =
        platform.percent(fraction, maxDecimals, localeTag)

    fun date(date: LocalDate, style: DateStyle = DateStyle.MEDIUM, localeTag: String? = null): String =
        platform.date(date, style, localeTag)

    /** A medium day with a short time ("Feb 8, 2024, 6:19 PM" / "08.02.2024, 18:19"). */
    fun dateTime(dateTime: LocalDateTime, localeTag: String? = null): String = platform.dateTime(dateTime, localeTag)

    fun yearMonth(month: YearMonth, style: MonthStyle, localeTag: String? = null): String =
        platform.yearMonth(month, style, localeTag)

    /** A month's full name (1 = January). */
    fun monthName(month: Int, localeTag: String? = null): String = platform.monthName(month, localeTag)

    /** The ISO 3166 two-letter region codes. */
    fun isoCountries(): List<String> = platform.isoCountries()

    /** A region's name; null for a code that is no region. */
    fun countryName(region: String, localeTag: String? = null): String? = platform.countryName(region, localeTag)
}
