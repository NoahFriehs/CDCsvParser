package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class RowKeysTest {

    private fun row(id: Int, day: Int, amount: Double, eur: Double = 1.0, card: Boolean = false) = Transaction(
        transactionId = id, description = "Buy BTC", walletId = id * 10, date = LocalDateTime(2026, 1, day, 12, 0),
        currencyType = "BTC", amount = amount, nativeAmount = eur,
        transactionType = TransactionType.crypto_purchase, isCard = card,
    )

    @Test
    fun aRowIsFoundAgainUnderItsNewId() {
        val keys = RowKeys()
        keys.note(listOf(row(1, 1, 0.5), row(2, 2, 0.7)))
        // Read again: new ids, another order, a new EUR value.
        val again = listOf(row(12, 2, 0.7, eur = 9.0), row(11, 1, 0.5, eur = 8.0), row(13, 3, 0.1))
        keys.note(again)
        assertEquals(setOf(11, 12), keys.resolve(listOf(1, 2), again))
        assertEquals(setOf(13), keys.resolve(listOf(13), again))
    }

    @Test
    fun equalRowsKeepTheirCount() {
        val keys = RowKeys()
        keys.note(listOf(row(1, 1, 0.5), row(2, 1, 0.5)))
        val again = listOf(row(11, 1, 0.5), row(12, 1, 0.5))
        keys.note(again)
        assertEquals(setOf(11, 12), keys.resolve(listOf(1, 2), again))
        assertEquals(setOf(12), keys.resolve(listOf(2), again))
    }

    @Test
    fun aRowThatIsGoneAndACardRowAreNotMixedUp() {
        val keys = RowKeys()
        keys.note(listOf(row(1, 1, 0.5)))
        val again = listOf(row(11, 1, 0.5, card = true))
        keys.note(again)
        assertEquals(setOf(1), keys.resolve(listOf(1), again))
    }

    @Test
    fun anEmptiedModelIsForgotten() {
        val keys = RowKeys()
        keys.note(listOf(row(1, 1, 0.5)))
        keys.forget()
        val again = listOf(row(11, 1, 0.5))
        keys.note(again)
        assertEquals(setOf(1), keys.resolve(listOf(1), again))
    }
}
