package at.msd.friehs_bicha.cdcsvparser.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.pow
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** [NumberText] writes what the JDK formatters write, over fixed edge cases and random values. */
class NumberTextJdkTest {

    private val random = Random(42)
    private val values = listOf(0.0, -0.0, 0.004, -0.004, 0.005, 1.25, -1.35, 2.675, 999.995, 1234.565, -98765.4321, 1e-8, 1e7, 1e15) +
        List(3_000) { (random.nextDouble() - 0.5) * 10.0.pow(random.nextInt(-8, 13)) }
    private val locales = listOf(Locale.US, Locale.GERMANY)

    private fun symbols(l: Locale) = DecimalFormatSymbols.getInstance(l).let {
        val percent = NumberFormat.getPercentInstance(l) as DecimalFormat
        NumberSymbols(it.decimalSeparator.toString(), it.groupingSeparator.toString(), percent.positivePrefix, percent.positiveSuffix)
    }

    @Test
    fun fixedMatchesStringFormat() {
        for (l in locales) for (v in values) for (d in listOf(0, 1, 2, 8)) {
            assertEquals("$l $v $d", String.format(l, "%.${d}f", v), NumberText.fixed(v, d, symbols(l)))
        }
    }

    @Test
    fun significantMatchesG() {
        for (v in values) assertEquals("$v", String.format(Locale.ROOT, "%.10g", v), NumberText.significant(v, 10))
    }

    /**
     * Compared on the double's shortest digits: the JDK's DecimalFormat rounds
     * its exact binary value, Android's (ICU) the shortest digits.
     */
    @Test
    fun numberMatchesDecimalFormat() {
        for (l in locales) for ((pattern, range) in mapOf("#,##0.00" to (2 to 2), "#,##0" to (0 to 0), "#,##0.########" to (0 to 8))) {
            val format = DecimalFormat(pattern, DecimalFormatSymbols.getInstance(l)).apply { roundingMode = RoundingMode.HALF_EVEN }
            for (v in values) {
                val expected = format.format(BigDecimal.valueOf(v)).let { if (v.equals(-0.0)) "-$it" else it }
                assertEquals("$l $pattern $v", expected, NumberText.number(v, range.first, range.second, true, symbols(l)))
            }
        }
    }

    @Test
    fun percentAndParseMatch() {
        for (l in locales) {
            val percent = NumberFormat.getPercentInstance(l)
            for (f in listOf(0.0, 0.123, 0.5, 1.0, 2.345, -0.07, 12.34)) {
                assertEquals("$l $f", percent.format(BigDecimal.valueOf(f)), NumberText.percent(f, 0, symbols(l)))
            }
            for (text in listOf("-0,45", "1.234,56", "1,234.56", "12", "x")) {
                val expected = runCatching { DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(l)).parse(text)?.toDouble() }.getOrNull()
                assertEquals("$l $text", expected, NumberText.parse(text, symbols(l)))
            }
        }
    }
}
