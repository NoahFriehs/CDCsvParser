package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.text.DecimalFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** Each [Fmt] call writes what the JDK expression it replaces wrote, in English and German. */
class FmtTest {
    private lateinit var saved: Locale
    private val locales = listOf(Locale.US, Locale.GERMANY)
    private val values = listOf(0.0, -0.0, 0.004, -0.004, 0.005, 1.25, -1.35, 2.675, 1234.565, -98765.4321, 1e-8, 1e7, 12345678.9)

    @Before
    fun setUp() {
        saved = Locale.getDefault()
    }

    @After
    fun tearDown() = Locale.setDefault(saved)

    private fun eachLocale(block: (Locale) -> Unit) = locales.forEach {
        Locale.setDefault(it)
        block(it)
    }

    @Test
    fun fixedMatchesStringFormat() {
        for (v in values) for (d in 0..8) {
            assertEquals("$v %.${d}f", String.format(Locale.ROOT, "%.${d}f", v), Fmt.fixed(v, d))
            assertEquals(String.format(Locale.US, "%.${d}f", v), Fmt.fixed(v, d))
        }
        eachLocale { l ->
            for (v in values) assertEquals("$l $v", String.format(l, "%.1f", v), Fmt.fixed(v, 1, Fmt.languageTag()))
        }
    }

    @Test
    fun signedFixedMatchesThePlusFlag() {
        for (v in values) assertEquals("$v", String.format(Locale.ROOT, "%+.2f", v), Fmt.signedFixed(v, 2))
    }

    @Test
    fun significantMatchesG() {
        for (v in values + listOf(1e-5, 123.456, 1e10, 9_999_999_999.5)) {
            assertEquals("$v", String.format(Locale.US, "%.10g", v), Fmt.significant(v, 10))
        }
    }

    @Test
    fun numberMatchesDecimalFormatPatterns() = eachLocale { l ->
        for (v in values) {
            assertEquals("$l $v", DecimalFormat("#,##0.00").format(v), Fmt.number(v, 2, 2))
            assertEquals("$l $v", DecimalFormat("#,##0").format(v), Fmt.number(v, 0, 0))
            assertEquals("$l $v", DecimalFormat("#,##0.000000").format(v), Fmt.number(v, 6, 6))
            assertEquals("$l $v", DecimalFormat("#0.00000").format(v), Fmt.number(v, 5, 5, grouping = false))
            assertEquals("$l $v", DecimalFormat("#,##0.########").format(v), Fmt.number(v, 0, 8))
            val numberInstance = NumberFormat.getNumberInstance(l).apply { maximumFractionDigits = 2 }
            assertEquals("$l $v", numberInstance.format(v), Fmt.number(v, 0, 2))
        }
    }

    @Test
    fun parseNumberReadsTheLocalesGrouping() = eachLocale { l ->
        for (text in listOf("-0,45", "1.234,56", "1,234.56", "12", "x")) {
            val expected = runCatching { DecimalFormat("#,##0.##").parse(text)?.toDouble() }.getOrNull()
            assertEquals("$l $text", expected, Fmt.parseNumber(text))
        }
    }

    @Test
    fun percentMatchesPercentInstance() = eachLocale { l ->
        for (f in listOf(0.0, 0.123, 0.5, 1.0, 2.345, -0.07)) {
            val expected = NumberFormat.getPercentInstance(l).apply { maximumFractionDigits = 0 }.format(f)
            assertEquals("$l $f", expected, Fmt.percent(f))
        }
    }

    @Test
    fun datesMatchTheLocalizedFormatters() = eachLocale { l ->
        val day = LocalDate.of(2024, 2, 8)
        val time = LocalDateTime.of(2024, 2, 8, 18, 19)
        assertEquals(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(l).format(day),
            Fmt.date(day.toKotlinLocalDate()),
        )
        assertEquals(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(l).format(day),
            Fmt.date(day.toKotlinLocalDate(), DateStyle.SHORT),
        )
        assertEquals(
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(l).format(time),
            Fmt.dateTime(time.toKotlinLocalDateTime()),
        )
        for (m in 1..12) {
            val ym = YearMonth.of(2026, m)
            val kym = kotlinx.datetime.YearMonth(2026, m)
            assertEquals(DateTimeFormatter.ofPattern("MMMM yyyy", l).format(ym), Fmt.yearMonth(kym, MonthStyle.LONG))
            assertEquals(DateTimeFormatter.ofPattern("LLLL yyyy", l).format(ym), Fmt.yearMonth(kym, MonthStyle.STANDALONE))
            assertEquals(DateTimeFormatter.ofPattern("MMM yy", l).format(ym), Fmt.yearMonth(kym, MonthStyle.AXIS))
            assertEquals(ym.month.getDisplayName(TextStyle.FULL, l), Fmt.monthName(m))
        }
    }

    @Test
    fun localeQueries() {
        Locale.setDefault(Locale.GERMANY)
        assertTrue(Fmt.isGerman())
        assertEquals("de-DE", Fmt.languageTag())
        assertEquals("German", Fmt.displayLanguageEnglish())
        assertEquals("Deutschland", Fmt.countryName("DE"))
        assertEquals("Germany", Fmt.countryName("DE", Fmt.ENGLISH))
        assertNull(Fmt.countryName("1"))
        assertTrue("AT" in Fmt.isoCountries())
        Locale.setDefault(Locale.US)
        assertFalse(Fmt.isGerman())
    }

    /** Switzerland and Liechtenstein write German with a decimal dot. */
    @Test
    fun aTypedNumberFollowsTheRegionsDecimalMark() {
        for (tag in listOf("de-CH", "de-LI")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            assertEquals(tag, 1.125, TypedNumber.parse("1.125")!!, 0.0)
            assertEquals(tag, "2.125", TypedNumber.editText(2.125))
        }
        for (tag in listOf("de-DE", "de-AT")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            assertEquals(tag, 1125.0, TypedNumber.parse("1.125")!!, 0.0)
            assertEquals(tag, "2,125", TypedNumber.editText(2.125))
        }
    }
}
