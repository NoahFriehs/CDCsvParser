package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.widget.Sparkline
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetSnapshot
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The home-screen widget's snapshot: hero parity, texts, privacy, staleness, file round trip. */
class WidgetSnapshotTest {

    private val de = Locale.GERMANY
    private val hero = SummaryDelta(
        headlineEur = 12345.678,
        isNetWorth = true,
        deltaEur = -60.0,
        deltaPercent = -1.25,
        basis = DeltaBasis.DAY,
    )

    private fun snapshot(summary: SummaryDelta = hero, currency: String = "EUR", perEur: Double = 1.0) =
        WidgetSnapshot.of(summary, listOf(1.0, 2.0), nowMs = 1_000L, currency = currency, perEur = perEur)

    @Test
    fun takesTheHeroFiguresUnchanged() {
        val s = snapshot(hero.copy(basis = DeltaBasis.THIRTY_DAYS))
        assertEquals(hero.headlineEur, s.headlineEur, 0.0)
        assertEquals(hero.deltaEur, s.deltaEur)
        assertEquals(hero.deltaPercent, s.deltaPercent)
        assertTrue(s.isNetWorth)
        assertTrue(s.basis30d)
    }

    @Test
    fun headlineAndChipLikeTheHero() {
        val s = snapshot()
        assertEquals("12.345,68 €", s.headlineText(privacy = false, locale = de))
        assertEquals("▼ 1,3 % 60,00 € seit gestern", s.deltaText("seit gestern", privacy = false, locale = de))
    }

    @Test
    fun privacyMasksAmountsButKeepsThePercent() {
        val s = snapshot()
        assertEquals("••••", s.headlineText(privacy = true, locale = de))
        assertEquals("▼ 1,3 % seit gestern", s.deltaText("seit gestern", privacy = true, locale = de))
    }

    @Test
    fun missingDeltaShowsTheDashNeverZero() {
        val s = snapshot(hero.copy(deltaEur = null, deltaPercent = null))
        assertEquals("– vs yesterday", s.deltaText("vs yesterday", privacy = false, locale = Locale.US))
    }

    @Test
    fun undefinedPercentKeepsTheAmount() {
        val s = snapshot(hero.copy(deltaEur = 5.0, deltaPercent = null))
        assertEquals("▲ 5.00 € vs yesterday", s.deltaText("vs yesterday", privacy = false, locale = Locale.US))
    }

    @Test
    fun displayCurrencyIsAppliedFromTheSnapshot() {
        val s = snapshot(currency = "USD", perEur = 2.0)
        assertEquals("24,691.36 $", s.headlineText(privacy = false, locale = Locale.US))
    }

    @Test
    fun staleAfterADay() {
        val s = snapshot()
        assertFalse(s.isStale(1_000L + WidgetSnapshot.STALE_MS))
        assertTrue(s.isStale(1_001L + WidgetSnapshot.STALE_MS))
    }

    @Test
    fun sparkKeepsTheLast30Days() {
        val s = WidgetSnapshot.of(hero, (1..40).map { it.toDouble() }, 0L, "EUR", 1.0)
        assertEquals(30, s.spark.size)
        assertEquals(40.0, s.spark.last(), 0.0)
    }

    @Test
    fun jsonRoundTripAndSameFigures() {
        val s = snapshot()
        val back = WidgetSnapshot.decode(WidgetSnapshot.encode(s))
        assertEquals(s, back)
        assertTrue(s.sameFigures(s.copy(writtenAtMs = 99L)))
        assertFalse(s.sameFigures(s.copy(headlineEur = 1.0)))
        assertFalse(s.sameFigures(null))
    }

    @Test
    fun brokenFileReadsAsNoSnapshot() {
        assertNull(WidgetSnapshot.decode(""))
        assertNull(WidgetSnapshot.decode("{\"headlineEur\":1.0}"))
        assertNull(WidgetSnapshot.decode(WidgetSnapshot.encode(snapshot(perEur = 0.0))))
    }

    @Test
    fun sparklinePointsSpanTheBox() {
        val pts = Sparkline.points(listOf(1.0, 3.0, 2.0), width = 104f, height = 54f, pad = 2f)
        assertEquals(6, pts.size)
        assertEquals(2f, pts[0], 1e-4f)
        assertEquals(52f, pts[1], 1e-4f) // lowest value at the bottom
        assertEquals(52f, pts[2], 1e-4f)
        assertEquals(2f, pts[3], 1e-4f) // highest at the top
        assertEquals(102f, pts[4], 1e-4f)
        assertEquals(27f, pts[5], 1e-4f)
    }

    @Test
    fun sparklineFlatAndTooShort() {
        val flat = Sparkline.points(listOf(5.0, 5.0), 100f, 40f, 2f)
        assertEquals(20f, flat[1], 0f)
        assertEquals(20f, flat[3], 0f)
        assertEquals(0, Sparkline.points(listOf(5.0), 100f, 40f, 2f).size)
    }
}
