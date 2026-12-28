package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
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
    fun aCoreThatFailsAtOnceDoesNotThrow() {
        DesktopApp.finish { throw CoreBusyException(IllegalStateException("no answer")) }
    }
}
