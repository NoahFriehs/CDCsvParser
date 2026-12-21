package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.CORE_WALL_CLOCK
import at.msd.friehs_bicha.cdcsvparser.app.DAY_MINUTE
import at.msd.friehs_bicha.cdcsvparser.app.DAY_SECOND
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.random.Random
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toJavaYearMonth
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import kotlinx.datetime.toKotlinYearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Each helper and format against the java.time expression it replaced. */
class DatesTest {

    private val random = Random(248)
    private fun day(): LocalDate = LocalDate.fromEpochDays(random.nextInt(-800, 40_000))

    @Test
    fun dayMathMatchesJavaTime() {
        repeat(4000) {
            val d = day()
            val j = d.toJavaLocalDate()
            val n = random.nextInt(-400, 400)
            assertEquals(j.plusDays(n.toLong()), d.plusDays(n).toJavaLocalDate())
            assertEquals(j.minusDays(n.toLong()), d.minusDays(n).toJavaLocalDate())
            assertEquals(j.plusWeeks(n.toLong()), d.plusWeeks(n.toLong()).toJavaLocalDate())
            assertEquals(j.minusWeeks(n.toLong()), d.minusWeeks(n.toLong()).toJavaLocalDate())
            assertEquals(j.plusMonths(n.toLong()), d.plusMonths(n).toJavaLocalDate())
            assertEquals(j.minusMonths(n.toLong()), d.minusMonths(n).toJavaLocalDate())
            assertEquals(j.plusYears(n.toLong() / 10), d.plusYears(n / 10).toJavaLocalDate())
            assertEquals(j.minusYears(n.toLong() / 10), d.minusYears(n / 10).toJavaLocalDate())
            assertEquals(j.lengthOfMonth(), d.lengthOfMonth())
            assertEquals(j.withDayOfYear(1), d.startOfYear().toJavaLocalDate())
            assertEquals(j.withDayOfMonth(1), d.withDayOfMonth(1).toJavaLocalDate())
            assertEquals(j.toEpochDay(), d.toEpochDays())
        }
    }

    @Test
    fun monthEndsClampLikeJavaTime() {
        val jan31 = LocalDate(2024, 1, 31)
        assertEquals(LocalDate(2024, 2, 29), jan31.plusMonths(1))
        assertEquals(LocalDate(2023, 2, 28), LocalDate(2024, 2, 29).minusYears(1))
        assertEquals(LocalDate(2023, 11, 30), LocalDate(2024, 3, 31).minusMonths(4))
    }

    @Test
    fun yearMonthMathMatchesJavaTime() {
        repeat(2000) {
            val m = day().let { YearMonth(it.year, it.month) }
            val j = m.toJavaYearMonth()
            val n = random.nextInt(-300, 300)
            assertEquals(j.plusMonths(n.toLong()), m.plusMonths(n).toJavaYearMonth())
            assertEquals(j.minusMonths(n.toLong()), m.minusMonths(n).toJavaYearMonth())
            assertEquals(j.plusYears(n.toLong() / 10), m.plusYears(n / 10).toJavaYearMonth())
            assertEquals(j.minusYears(n.toLong() / 10), m.minusYears(n / 10).toJavaYearMonth())
            assertEquals(j.atEndOfMonth(), m.lastDay.toJavaLocalDate())
            assertEquals(j.toString(), m.toString())
            assertEquals(j, YearMonth.parse(j.toString()).toJavaYearMonth())
        }
    }

    @Test
    fun textFormsMatchJavaTime() {
        val times = listOf(
            java.time.LocalDateTime.of(2026, 1, 1, 0, 0),
            java.time.LocalDateTime.of(2026, 2, 28, 23, 59, 7),
            java.time.LocalDateTime.of(2024, 2, 29, 12, 0, 0, 120_000_000),
            java.time.LocalDateTime.of(2024, 7, 9, 3, 4, 5, 1),
        )
        val minute = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
        val second = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        val wall = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
        for (j in times) {
            val k = j.toKotlinLocalDateTime()
            assertEquals(j.toString(), k.toString())
            assertEquals(j, LocalDateTime.parse(j.toString()).toJavaLocalDateTime())
            assertEquals(j.toLocalDate().toString(), k.date.toString())
            assertEquals(j.format(minute), DAY_MINUTE.format(k))
            assertEquals(j.format(second), DAY_SECOND.format(k))
            assertEquals(j.format(wall), CORE_WALL_CLOCK.format(k))
            assertEquals(j.plusSeconds(86_399), k.plusSeconds(86_399).toJavaLocalDateTime())
        }
    }

    @Test
    fun strictParsesRejectWhatJavaTimeRejected() {
        val strict = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss").withResolverStyle(ResolverStyle.STRICT)
        for (text in listOf("2026-02-30T10:00:00", "2023-02-29T00:00:00", "2026-13-01T00:00:00", "2026-01-01T24:00:00", "2026-01-01T10:00")) {
            assertNull(text, runCatching { java.time.LocalDateTime.parse(text, strict) }.getOrNull())
            assertNull(text, runCatching { LocalDateTime.parse(text, CORE_WALL_CLOCK) }.getOrNull())
        }
        assertEquals(LocalDateTime(2024, 2, 29, 10, 0, 0), LocalDateTime.parse("2024-02-29T10:00:00", CORE_WALL_CLOCK))
        assertNull(runCatching { LocalDateTime.parse("2026-02-30 10:00", DAY_MINUTE) }.getOrNull())
        for (text in listOf("2023-02-29", "2026-04-31", "2026-1-01", "")) {
            assertNull(text, runCatching { java.time.LocalDate.parse(text) }.getOrNull())
            val failure = runCatching { LocalDate.parse(text) }.exceptionOrNull()
            // The line readers catch IllegalArgumentException.
            assertTrue(text, failure is IllegalArgumentException)
        }
    }

    @Test
    fun todayIsTheDeviceZonesDay() {
        val before = java.time.LocalDate.now()
        val today = LocalDate.now()
        val after = java.time.LocalDate.now()
        assertTrue(today == before.toKotlinLocalDate() || today == after.toKotlinLocalDate())
        val months = setOf(java.time.YearMonth.from(before), java.time.YearMonth.from(after)).map { it.toKotlinYearMonth() }
        assertTrue(YearMonth.now() in months)
    }
}
