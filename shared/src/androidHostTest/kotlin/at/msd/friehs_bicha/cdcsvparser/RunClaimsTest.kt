package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportRun
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RunClaims
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunClaimsTest {

    @Test
    fun eachRunIsClaimedOnce() {
        val claims = RunClaims()
        val run = ImportRun(seq = 1, dedupNote = true)
        assertTrue(claims.claim(run))
        assertFalse(claims.claim(run))
    }

    @Test
    fun aNewerRunIsClaimedAfterAnOlderOne() {
        val claims = RunClaims()
        assertTrue(claims.claim(ImportRun(seq = 1)))
        assertTrue(claims.claim(ImportRun(seq = 2)))
    }

    @Test
    fun anOlderRunIsStaleOnceANewerOneWasClaimed() {
        val claims = RunClaims()
        assertTrue(claims.claim(ImportRun(seq = 5)))
        assertFalse(claims.claim(ImportRun(seq = 4)))
    }
}
