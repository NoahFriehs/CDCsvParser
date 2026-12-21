package at.msd.friehs_bicha.cdcsvparser.app

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bank-balance and flow-mark ids are stored in the user's sheets: the
 * common hex form must spell every hash as the JVM's unsigned hex did,
 * negative hashes included.
 */
class StoredIdTest {

    private val keys = listOf("", "DE89370400440532013000", "Giro", "tr-cash", "ÄÖÜ €", "x".repeat(300))

    @Test
    fun bankIdsMatchTheJvmHexForm() {
        for (k in keys) assertEquals(k, "bk-" + Integer.toHexString(k.hashCode()), BankBalanceLine.idFor(k))
    }

    @Test
    fun flowMarkIdsMatchTheJvmHexForm() {
        for (k in keys) assertEquals(k, "fl-" + Integer.toHexString(k.hashCode()), FlowLines.markId(k))
    }

    @Test
    fun theKeysCoverNegativeHashes() {
        assertEquals(true, keys.any { it.hashCode() < 0 })
    }
}
