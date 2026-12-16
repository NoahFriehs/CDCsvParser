package at.msd.friehs_bicha.cdcsvparser.transactions

import java.math.BigDecimal
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class TransactionDataDateTest {

    private fun at(year: Int, month: Int, day: Int, h: Int, m: Int, s: Int) =
        Calendar.getInstance().run {
            clear()
            set(year, month, day, h, m, s)
            time
        }

    private fun tx(year: Int, month: Int, day: Int, h: Int, m: Int, s: Int) =
        Transaction(
            transactionId = 0, description = "t", walletId = 0, date = at(year, month, day, h, m, s),
            currencyType = "BTC", amount = BigDecimal.ONE, nativeAmount = BigDecimal.ONE,
            amountBonus = BigDecimal.ZERO, transactionType = TransactionType.crypto_purchase,
        )

    @Test
    fun fromTransactionKeepsTheDayOfMonth() {
        // 2024-03-14 was a Thursday: the day of the week (4) must not
        // replace the day of the month.
        val data = TransactionData.fromTransaction(tx(2024, Calendar.MARCH, 14, 9, 30, 15))
        val cal = Calendar.getInstance().apply { time = data.date!! }
        assertEquals(2024, cal.get(Calendar.YEAR))
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH))
        assertEquals(14, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
        assertEquals(15, cal.get(Calendar.SECOND))
    }

    @Test
    fun aSundayStaysInItsMonth() {
        // Day of the week 0 (Sunday) used to become "day 0" = the last day
        // of the previous month.
        val data = TransactionData.fromTransaction(tx(2024, Calendar.MARCH, 17, 0, 0, 0))
        val cal = Calendar.getInstance().apply { time = data.date!! }
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH))
        assertEquals(17, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun roundTripsBackIntoATransaction() {
        val original = tx(2023, Calendar.DECEMBER, 31, 23, 59, 59)
        assertEquals(original.date, Transaction.fromData(TransactionData.fromTransaction(original)).date)
    }

    @Test
    fun keepsTheFieldsTheCoreReadsBeyondTheDate() {
        val sale = Transaction(
            transactionId = 0, description = "t", walletId = 0, date = at(2024, Calendar.MAY, 2, 10, 0, 0),
            currencyType = "BTC", amount = BigDecimal.ONE, nativeAmount = BigDecimal.ONE,
            amountBonus = BigDecimal.ZERO, transactionType = TransactionType.crypto_purchase,
            transHash = "trs:", toCurrency = "EUR", toAmount = BigDecimal("123.45"),
            isOutsideTransaction = true, notes = "USD",
        )
        val data = TransactionData.fromTransaction(sale)
        assertEquals("trs:", data.transHash)
        assertEquals("EUR", data.toCurrency)
        assertEquals(123.45, data.toAmount, 1e-9)
        assertEquals(true, data.isOutsideTransaction)
        assertEquals("USD", data.notes)
        assertEquals("", data.transactionTypeString)
    }

    @Test
    fun aCardRowKeepsItsTypeText() {
        val card = Transaction(
            transactionId = 0, description = "Coffee", walletId = 0, date = null, currencyType = "EUR",
            amount = BigDecimal.ONE, nativeAmount = BigDecimal.ONE, amountBonus = BigDecimal.ZERO,
            transactionType = TransactionType.STRING, isCard = true, transactionTypeString = "Coffee shop",
        )
        assertEquals("Coffee shop", TransactionData.fromTransaction(card).transactionTypeString)
    }
}
