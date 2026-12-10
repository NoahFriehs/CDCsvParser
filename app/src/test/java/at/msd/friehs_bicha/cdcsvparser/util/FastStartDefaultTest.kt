package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertFalse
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
}
