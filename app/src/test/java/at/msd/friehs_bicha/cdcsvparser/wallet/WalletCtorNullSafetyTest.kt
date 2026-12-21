package at.msd.friehs_bicha.cdcsvparser.wallet

import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.util.toFirestoreMap
import at.msd.friehs_bicha.cdcsvparser.util.walletFromCloud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.LocalDateTime

/**
 * The wallet's cloud entry: every field written, a missing field read
 * back as a zeroed default instead of a crash.
 */
class WalletCtorNullSafetyTest {

    private fun tx(desc: String, amount: Double, currency: String): Transaction =
        Transaction(
            transactionId = 1,
            description = desc,
            walletId = 0,
            date = LocalDateTime(2022, 7, 20, 18, 19, 24),
            currencyType = currency,
            amount = amount,
            nativeAmount = amount,
            amountBonus = 0.0,
            transactionType = TransactionType.crypto_deposit,
        )

    @Test
    fun theCloudEntryCopiesAllFields() {
        val source = Wallet(1, "EUR", 105.0, 0.0, 47.5, isOutsideWallet = true)
        source.transactions.add(tx("spend", 5.0, "EUR"))
        val entry = source.toFirestoreMap()
        assertEquals(1L, entry["walletId"])
        assertEquals("EUR", entry["currencyType"])
        assertEquals(105.0, entry["amount"] as Double, 1e-6)
        assertEquals(0.0, entry["amountBonus"] as Double, 1e-6)
        assertEquals(47.5, entry["moneySpent"] as Double, 1e-6)
        assertEquals(true, entry["outsideWallet"])
        assertEquals(1, (entry["transactions"] as List<*>).size)
    }

    @Test
    fun anEmptyCloudEntryReadsAsAZeroedWallet() {
        val wallet = walletFromCloud(emptyMap<String, Any>())
        assertEquals(0, wallet.walletId)
        assertEquals("", wallet.currencyType)
        assertEquals(0.0, wallet.amount.toDouble(), 1e-6)
        assertEquals(0.0, wallet.amountBonus.toDouble(), 1e-6)
        assertEquals(0.0, wallet.moneySpent.toDouble(), 1e-6)
        assertFalse(wallet.isOutsideWallet)
        assertTrue(wallet.transactions.isEmpty())
    }

    @Test
    fun aCardWalletEntryCarriesNoNestedRows() {
        val card = Wallet(3, "Groceries", -3.5, isCard = true)
        card.transactions.add(tx("coffee", -3.5, "EUR"))
        val entry = card.toFirestoreMap()
        assertNull(entry["transactions"])
        assertEquals("Groceries", entry["transactionType"])
    }
}
