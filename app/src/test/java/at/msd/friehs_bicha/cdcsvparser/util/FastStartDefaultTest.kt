package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fast start defaults to on only for a fresh install; a stored choice always wins. */
class FastStartDefaultTest {

    @Test
    fun aStoredChoiceWins() {
        assertTrue(PreferenceHelper.fastStartDefault(stored = true, firstStart = false))
        assertFalse(PreferenceHelper.fastStartDefault(stored = false, firstStart = true))
    }

    @Test
    fun withoutAChoiceAFreshInstallIsOnAndAnOldOneOff() {
        assertTrue(PreferenceHelper.fastStartDefault(stored = null, firstStart = null))
        assertTrue(PreferenceHelper.fastStartDefault(stored = null, firstStart = true))
        assertFalse(PreferenceHelper.fastStartDefault(stored = null, firstStart = false))
    }

    @Test
    fun withoutAStoredChoiceTheLocalModelFollowsFastStart() {
        assertTrue(PreferenceHelper.dataLocalDefault(stored = null, fastStart = true))
        assertFalse(PreferenceHelper.dataLocalDefault(stored = null, fastStart = false))
        assertFalse(PreferenceHelper.dataLocalDefault(stored = false, fastStart = true))
        assertTrue(PreferenceHelper.dataLocalDefault(stored = true, fastStart = false))
    }

    @Test
    fun theFreshDefaultIsPinnedWhenTheFirstStartEnds() {
        // A fresh install without a choice: ending the first start keeps it on.
        assertEquals(true, PreferenceHelper.fastStartToPin(stored = null, before = null, after = false))
        assertEquals(true, PreferenceHelper.fastStartToPin(stored = null, before = true, after = false))
        // A stored choice, or no flip, stores nothing.
        assertNull(PreferenceHelper.fastStartToPin(stored = false, before = true, after = false))
        assertNull(PreferenceHelper.fastStartToPin(stored = null, before = false, after = false))
        assertNull(PreferenceHelper.fastStartToPin(stored = null, before = null, after = true))
    }
}
