package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.random.Random

/** [Decimal] writes what `java.math.BigDecimal` wrote at every site it replaced. */
class DecimalTest {

    private val edges = listOf(
        0.0, -0.0, 1.0, -1.0, 1000.0, 1e-8, -1e-8, 1e-5, 0.1, 0.5, 0.005, -0.005, 0.015, 1234.565,
        2.675, 99.995, 999.9999999, 1e7, 1e10, 1.5e-7, 123456789.123456789, -0.0001, 9.999999999,
        Double.MIN_VALUE, Double.MAX_VALUE, 1e21, 1e22, 0.30000000000000004,
    )

    private val randoms: List<Double> = Random(42).let { r ->
        List(4000) {
            when (it % 4) {
                0 -> r.nextDouble(-1e6, 1e6)
                1 -> r.nextDouble(-1.0, 1.0) * Math.pow(10.0, r.nextInt(-12, 12).toDouble())
                2 -> r.nextLong(-1_000_000_000L, 1_000_000_000L) / 100.0
                else -> Double.fromBits(r.nextLong()).takeIf { d -> d.isFinite() } ?: 1.0
            }
        }
    }

    @Test
    fun plainMatchesValueOfToPlainString() {
        for (v in edges + randoms) assertEquals("$v", BigDecimal.valueOf(v).toPlainString(), Decimal.plain(v))
    }

    @Test
    fun trimmedMatchesStripTrailingZeros() {
        for (v in edges + randoms) {
            assertEquals("$v", BigDecimal.valueOf(v).stripTrailingZeros().toPlainString(), Decimal.trimmed(v))
        }
    }

    @Test
    fun roundedMatchesHalfUpScale() {
        for (v in edges + randoms) {
            for (scale in listOf(0, 2, 6, 8)) {
                val expected = BigDecimal.valueOf(v).setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                assertEquals("$v @$scale", expected, Decimal.rounded(v, scale))
            }
        }
    }

    @Test
    fun trimmedTextReadsTheSignificantFormat() {
        for (v in edges + randoms) {
            val s = String.format(Locale.US, "%.10g", v)
            assertEquals(s, BigDecimal(s).stripTrailingZeros().toPlainString(), Decimal.trimmed(s))
        }
    }

    @Test
    fun pinnedEdges() {
        assertEquals("0", Decimal.trimmed(-0.0))
        assertEquals("0", Decimal.rounded(-0.001, 2))
        assertEquals("0.00000001", Decimal.trimmed(1e-8))
        assertEquals("1000", Decimal.trimmed(1000.0))
        assertEquals("1234.57", Decimal.rounded(1234.565, 2))
        assertEquals("0.000010", Decimal.plain(1e-5))
        assertEquals("-0.00000015", Decimal.trimmed("-1.5e-7"))
    }

    @Test
    fun notFiniteIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { Decimal.plain(Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { Decimal.trimmed(Double.POSITIVE_INFINITY) }
    }
}
