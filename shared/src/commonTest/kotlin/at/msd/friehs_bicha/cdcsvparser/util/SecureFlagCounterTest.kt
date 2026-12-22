package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecureFlagCounterTest {

    @Test
    fun singleScreenSetsAndClears() {
        val c = SecureFlagCounter()
        assertTrue(c.acquire())
        assertTrue(c.release())
    }

    @Test
    fun navigationOverlapKeepsTheFlag() {
        // Overview -> Net worth: the arriving screen acquires before the
        // leaving one is disposed; the flag must stay set throughout.
        val c = SecureFlagCounter()
        assertTrue(c.acquire())     // Overview
        assertFalse(c.acquire())    // Net worth arrives
        assertFalse(c.release())    // Overview disposed - flag stays
        assertTrue(c.release())     // Net worth left to an unprotected tab
    }

    @Test
    fun releaseWithoutAcquireFails() {
        assertFailsWith<IllegalStateException> { SecureFlagCounter().release() }
    }
}
