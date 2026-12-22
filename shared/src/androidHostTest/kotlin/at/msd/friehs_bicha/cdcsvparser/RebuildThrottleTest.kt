package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.nav.RebuildThrottle
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Performance card's rebuild throttle while the price pass publishes. */
class RebuildThrottleTest {

    private var now = 1_000L
    private val throttle = RebuildThrottle(intervalMs = 5_000, clock = { now })

    @Test
    fun firstBuildAndSettledStateNeverWait() {
        assertEquals(0, throttle.waitMs(loading = true, hasValue = false))
        throttle.built()
        assertEquals(0, throttle.waitMs(loading = false, hasValue = true))
    }

    @Test
    fun publishesDuringThePassWaitForTheRestOfTheInterval() {
        throttle.built()
        now += 400
        assertEquals(4_600, throttle.waitMs(loading = true, hasValue = true))
        now += 4_000
        assertEquals(600, throttle.waitMs(loading = true, hasValue = true))
        now += 1_000
        assertEquals(0, throttle.waitMs(loading = true, hasValue = true))
    }

    @Test
    fun aCardWithoutValueBuildsAtOnceEvenMidPass() {
        throttle.built()
        now += 100
        assertEquals(0, throttle.waitMs(loading = true, hasValue = false))
    }
}
