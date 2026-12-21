package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** [PlatformFmt] over the JDK formatters the screens used before. */
object AndroidFmt : PlatformFmt {

    private fun locale(tag: String?): Locale = when (tag) {
        null -> Locale.getDefault()
        Fmt.ROOT -> Locale.ROOT
        else -> Locale.forLanguageTag(tag)
    }

    /** Date formatters are immutable: one per style and locale (row lists format thousands of dates). */
    private val dateFormatters = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

    private fun dateFormatter(key: String, locale: Locale, build: () -> DateTimeFormatter): DateTimeFormatter =
        dateFormatters.getOrPut(key to locale) { build().withLocale(locale) }

    override fun languageTag(): String = Locale.getDefault().toLanguageTag()

    override fun language(): String = Locale.getDefault().language

    override fun displayLanguageEnglish(): String = Locale.getDefault().getDisplayLanguage(Locale.ENGLISH)

    override fun fixed(value: Double, decimals: Int, localeTag: String?): String =
        String.format(locale(localeTag), "%.${decimals}f", value)

    override fun significant(value: Double, digits: Int): String = String.format(Locale.ROOT, "%.${digits}g", value)

    private fun decimalFormat(minDecimals: Int, maxDecimals: Int, grouping: Boolean, localeTag: String?): DecimalFormat {
        val pattern = (if (grouping) "#,##0" else "#0") +
            (if (maxDecimals > 0) "." + "0".repeat(minDecimals) + "#".repeat(maxDecimals - minDecimals) else "")
        // No tag: the default FORMAT locale, as DecimalFormat(pattern) reads it.
        return if (localeTag == null) DecimalFormat(pattern)
        else DecimalFormat(pattern, DecimalFormatSymbols.getInstance(locale(localeTag)))
    }

    override fun number(value: Double, minDecimals: Int, maxDecimals: Int, grouping: Boolean, localeTag: String?): String =
        decimalFormat(minDecimals, maxDecimals, grouping, localeTag).format(value)

    override fun parseNumber(text: String, localeTag: String?): Double? =
        runCatching { decimalFormat(0, 2, true, localeTag).parse(text)?.toDouble() }.getOrNull()

    override fun percent(fraction: Double, maxDecimals: Int, localeTag: String?): String =
        NumberFormat.getPercentInstance(locale(localeTag)).apply { maximumFractionDigits = maxDecimals }.format(fraction)

    override fun date(date: LocalDate, style: DateStyle, localeTag: String?): String {
        val format = when (style) {
            DateStyle.MEDIUM -> FormatStyle.MEDIUM
            DateStyle.SHORT -> FormatStyle.SHORT
        }
        // Android's java.time has no 2-arg ofLocalizedDate(style, locale).
        return dateFormatter("date-$style", locale(localeTag)) { DateTimeFormatter.ofLocalizedDate(format) }
            .format(date.toJavaLocalDate())
    }

    override fun dateTime(dateTime: LocalDateTime, localeTag: String?): String =
        dateFormatter("dateTime", locale(localeTag)) { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
            .format(dateTime.toJavaLocalDateTime())

    override fun yearMonth(month: YearMonth, style: MonthStyle, localeTag: String?): String {
        val pattern = when (style) {
            MonthStyle.LONG -> "MMMM yyyy"
            MonthStyle.STANDALONE -> "LLLL yyyy"
            MonthStyle.AXIS -> "MMM yy"
        }
        val locale = locale(localeTag)
        return dateFormatter(pattern, locale) { DateTimeFormatter.ofPattern(pattern, locale) }
            .format(java.time.YearMonth.of(month.year, month.month.ordinal + 1))
    }

    override fun monthName(month: Int, localeTag: String?): String =
        java.time.Month.of(month).getDisplayName(TextStyle.FULL, locale(localeTag))

    override fun isoCountries(): List<String> = Locale.getISOCountries().toList()

    override fun countryName(region: String, localeTag: String?): String? =
        runCatching { Locale.Builder().setRegion(region).build().getDisplayCountry(locale(localeTag)) }
            .getOrNull()?.ifEmpty { null }
}
