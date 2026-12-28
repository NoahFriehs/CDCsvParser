package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Closing the window ends the process, whatever the core is doing. */
class DesktopFinishTest {

    @BeforeTest
    fun setUp() {
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
    }

    @AfterTest
    fun tearDown() = PreferenceStore.resetForTest()

    @Test
    fun aBusyCoreNeitherThrowsNorHoldsTheEndUp() {
        val start = TimeSource.Monotonic.markNow()
        DesktopApp.finish(limitMs = 200) {
            Thread.sleep(3_000)
            throw CoreBusyException(IllegalStateException("no answer"))
        }
        assertTrue(start.elapsedNow() < 2.seconds, "waited ${start.elapsedNow()}")
    }

    @Test
    fun aKeyTypedJustNowIsStored() {
        var stored = false
        ServicePrefs.coinGeckoKeyTyping.later { stored = true }
        DesktopApp.finish { }
        assertTrue(stored)
    }

    @Test
    fun theCheckFollowsTheClockOnTheWall() {
        val hour = 3_600_000L
        val now = 1_000 * hour
        // Slept through the six hours, whatever the process counted.
        assertTrue(DesktopApp.checkIsDue(now, lastDone = now - 6 * hour, lastTry = now - 6 * hour))
        assertFalse(DesktopApp.checkIsDue(now, lastDone = now - 5 * hour, lastTry = now - 5 * hour))
        // No network right after waking up: again in a quarter of an hour, not in six.
        assertFalse(DesktopApp.checkIsDue(now, lastDone = now - 9 * hour, lastTry = now - hour / 10))
        assertTrue(DesktopApp.checkIsDue(now, lastDone = now - 9 * hour, lastTry = now - hour / 4))
        // The clock was set back.
        assertTrue(DesktopApp.checkIsDue(now, lastDone = now + 99 * hour, lastTry = now + 99 * hour))
    }

    @Test
    fun aCoreThatFailsAtOnceDoesNotThrow() {
        DesktopApp.finish { throw CoreBusyException(IllegalStateException("no answer")) }
    }
}
