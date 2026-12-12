package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.ChainKeys
import at.msd.friehs_bicha.cdcsvparser.sync.ChainSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watch-only key scan says when its address cap, not the gap limit, ended it. */
class ChainScanTest {

    private val key = ChainKeys.parseExtended(
        "xpub6D4BDPcP2GT577Vvch3R8wDkScZWzQzMMUm3PWbmWvVJrZwQY4VUNgqFJPMM3No2dFDFGTsxxpG5uJh7n7epu4trkrX7x7DogT5Uv6fcLW5",
        false,
    )

    @Test
    fun aKeyUsedPastTheCapIsMarkedCapped() {
        val scan = ChainSync.scan(key) { batch -> batch.toSet() }
        assertTrue(scan.capped)
    }

    @Test
    fun theGapLimitEndsAScanUncapped() {
        val scan = ChainSync.scan(key) { emptySet() }
        assertFalse(scan.capped)
        assertEquals(2 * ChainSync.GAP, scan.all.size)
    }
}
