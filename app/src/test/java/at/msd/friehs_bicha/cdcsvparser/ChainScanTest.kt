package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.sync.ChainApi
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
        val scan = ChainSync.scan(key, max = 40) { batch -> batch.toSet() }
        assertTrue(scan.capped)
        assertEquals(ChainSync.PARTIAL_CHANGE, scan.partial)
    }

    @Test
    fun onlyTheReceiveChainCappedKeepsThePayments() {
        var batches = 0
        val scan = ChainSync.scan(key, max = 40) { batch -> if (++batches <= 2) batch.toSet() else emptySet() }
        assertEquals(ChainSync.PARTIAL_ADDRESSES, scan.partial)
    }

    /** 1 coin in, 0.1 paid, 0.9 back to a change address the capped scan never derived. */
    @Test
    fun aPaymentWithUnknownChangeIsLeftOut() {
        val payment = ChainApi.UtxoTx("t1", 1_700_000_000, listOf("own" to 100L), listOf("shop" to 10L, "change" to 90L))
        val receipt = ChainApi.UtxoTx("t2", 1_700_000_000, listOf("x" to 50L), listOf("own" to 5L, "x" to 45L))
        val rows = ChainApi.renderUtxo(listOf(payment, receipt), setOf("own"), "BTC", "L", changeUnknown = true)
        assertEquals(listOf("t2"), rows.map(ChainApi::idOf))
    }

    @Test
    fun theGapLimitEndsAScanUncapped() {
        val scan = ChainSync.scan(key) { emptySet() }
        assertFalse(scan.capped)
        assertEquals(2 * ChainSync.GAP, scan.all.size)
    }
}
