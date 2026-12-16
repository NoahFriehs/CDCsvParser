package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.transactions.CCDBTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.DBTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.wallet.CCDBWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.CDCWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.DBWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletData
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The cloud document shape (keys AND value types) and what the restore
 * readers rebuild from it. Older app versions read these documents, so
 * the shape must not move when the model classes change.
 */
class CloudModelPinsTest {

    private val swapDate = LocalDateTime.of(2024, 3, 9, 14, 5, 7)
    private val cardDate = LocalDateTime.of(2024, 4, 30, 23, 59, 1)

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun stamp(t: LocalDateTime) = Timestamp(millis(t) / 1000, 0)

    private fun swap(): Transaction = Transaction(
        41, "BTC -> ETH", 7, 0, Date(millis(swapDate)), "BTC",
        BigDecimal("0.5"), BigDecimal("1000.25"), BigDecimal("0.01"), TransactionType.viban_purchase,
        "cdc:abc", "ETH", BigDecimal("8"), false, "note"
    ).apply { source = "cdc" }

    private fun deposit(): Transaction = Transaction(
        42, "in", 8, 0, Date(millis(swapDate)), "EUR",
        BigDecimal("100"), BigDecimal("100"), null, null, null, null, null, true, ""
    )

    private fun cardTx(): CroCardTransaction = CroCardTransaction(
        43, "Coffee", 3, 0, Date(millis(cardDate)), "EUR",
        BigDecimal("-3.5"), BigDecimal("-3.5"), BigDecimal.ZERO, TransactionType.STRING,
        "card:1", null, null, false, "", "Coffee shop"
    )

    private fun cryptoWallet() = Wallet(7, "BTC", BigDecimal("0.5"), BigDecimal("0.01"), BigDecimal("1000.25"))
        .apply { transactions.add(swap()) }

    private fun outsideWallet() = Wallet(8, "EUR", BigDecimal("100"), BigDecimal.ZERO, BigDecimal("100"), true)
        .apply { transactions.add(deposit()) }

    private fun cardWallet() = CroCardWallet(
        3L, "Groceries", -3.5, 0.0, -3.5, false, mutableListOf<CroCardTransaction?>(cardTx()), "Groceries"
    )

    /** The upload path's collections map for the fixture model. */
    private fun collections(): HashMap<String, Any> = buildCollectionsMap(
        listOf(DBWallet(cryptoWallet())),
        listOf(DBWallet(outsideWallet())),
        listOf(DBTransaction(swap()), DBTransaction(deposit())),
        listOf(CCDBWallet(cardWallet())),
        listOf(CCDBTransaction(cardTx())),
    )

    private val swapMap: Map<String, Any> = mapOf(
        "transactionId" to 41L, "description" to "BTC -> ETH", "walletId" to 7, "fromWalletId" to 0,
        "date" to stamp(swapDate), "currencyType" to "BTC", "amount" to 0.5, "nativeAmount" to 1000.25,
        "amountBonus" to 0.01, "transactionType" to "viban_purchase", "transHash" to "cdc:abc",
        "toCurrency" to "ETH", "toAmount" to 8.0, "outsideTransaction" to false,
    )

    private val depositMap: Map<String, Any> = mapOf(
        "transactionId" to 42L, "description" to "in", "walletId" to 8, "fromWalletId" to 0,
        "date" to stamp(swapDate), "currencyType" to "EUR", "amount" to 100.0, "nativeAmount" to 100.0,
        "outsideTransaction" to true,
    )

    private val cardTxMap: Map<String, Any> = mapOf(
        "transactionId" to 43L, "description" to "Coffee", "walletId" to 3, "fromWalletId" to 0,
        "date" to stamp(cardDate), "currencyType" to "EUR", "amount" to -3.5, "nativeAmount" to -3.5,
        "amountBonus" to 0.0, "transactionType" to "STRING", "transHash" to "card:1",
        "outsideTransaction" to false, "transactionTypeString" to "Coffee shop",
    )

    @Test
    fun theUploadMapKeepsItsKeysAndValueTypes() {
        val expected = mapOf(
            "wallets" to listOf(
                mapOf(
                    "walletId" to 7L, "currencyType" to "BTC", "amount" to 0.5, "amountBonus" to 0.01,
                    "moneySpent" to 1000.25, "outsideWallet" to false, "transactions" to listOf(swapMap),
                )
            ),
            "outsideWallets" to listOf(
                mapOf(
                    "walletId" to 8L, "currencyType" to "EUR", "amount" to 100.0, "amountBonus" to 0.0,
                    "moneySpent" to 100.0, "outsideWallet" to true, "transactions" to listOf(depositMap),
                )
            ),
            "transactions" to listOf(swapMap, depositMap),
            "cardWallets" to listOf(
                mapOf(
                    "walletId" to 3L, "currencyType" to "Groceries", "amount" to -3.5, "amountBonus" to 0.0,
                    // No nested list: card rows ride only in "cardTransactions", which is
                    // also the only list the restore reads for them.
                    "moneySpent" to -3.5, "outsideWallet" to false, "transactionType" to "Groceries",
                )
            ),
            "cardTransactions" to listOf(cardTxMap),
        )
        assertEquals(leaves(expected).joinToString("\n"), leaves(collections()).joinToString("\n"))
    }

    /**
     * Every leaf as "path = value (class)", sorted: 7 (Int) and 7L (Long)
     * are equal in a map compare but different document values.
     */
    private fun leaves(value: Any?, path: String = ""): List<String> = when (value) {
        is Map<*, *> -> value.entries.flatMap { (k, v) -> leaves(v, "$path/$k") }.sorted()
        is List<*> -> value.withIndex().flatMap { (i, v) -> leaves(v, "$path[$i]") }
        else -> listOf("$path = $value (${value?.javaClass?.simpleName})")
    }

    @Suppress("UNCHECKED_CAST")
    private fun HashMap<String, Any>.list(key: String) = this[key] as List<HashMap<String, *>>

    @Test
    fun aRestoredTransactionFeedsTheCoreTheSameFields() {
        val data = TransactionData.fromTransaction(Transaction.fromDb(collections().list("transactions")[0]))
        assertEquals(41, data.transactionId)
        assertEquals("BTC -> ETH", data.description)
        assertEquals(7, data.walletId)
        assertEquals("BTC", data.currencyType)
        assertEquals(0.5, data.amount, 0.0)
        assertEquals(1000.25, data.nativeAmount, 0.0)
        assertEquals(0.01, data.amountBonus, 0.0)
        assertEquals(TransactionType.viban_purchase, data.transactionType)
        assertEquals("cdc:abc", data.transHash)
        assertEquals("ETH", data.toCurrency)
        assertEquals(8.0, data.toAmount, 0.0)
        assertEquals(false, data.isOutsideTransaction)
        assertEquals("", data.transactionTypeString)
        // Notes and source never rode in the collections: the own export carries them.
        assertEquals("", data.notes)
        assertEquals("", data.source)
        assertEquals(Date(millis(swapDate)), data.date)
    }

    @Test
    fun aRestoredCardTransactionKeepsItsMerchantText() {
        val data = TransactionData.fromTransaction(
            CroCardTransaction.fromDb(collections().list("cardTransactions")[0])
        )
        assertEquals(43, data.transactionId)
        assertEquals(3, data.walletId)
        assertEquals(-3.5, data.amount, 0.0)
        assertEquals(TransactionType.STRING, data.transactionType)
        assertEquals("Coffee shop", data.transactionTypeString)
        assertEquals("card:1", data.transHash)
        assertEquals("", data.toCurrency)
        assertEquals(Date(millis(cardDate)), data.date)
    }

    @Test
    fun restoredWalletsFeedTheCoreTheSameFields() {
        val crypto = WalletData.fromWallet(CDCWallet.fromDb(collections().list("wallets")[0]))
        assertEquals(WalletData(7, "BTC", 0.5, 0.5, 0.01, 1000.25, false, ""), crypto)
        val outside = WalletData.fromWallet(CDCWallet.fromDb(collections().list("outsideWallets")[0]))
        assertEquals(WalletData(8, "EUR", 100.0, 100.0, 0.0, 100.0, true, ""), outside)
        val card = WalletData.fromWallet(CroCardWallet.fromDb(collections().list("cardWallets")[0]))
        assertEquals(WalletData(3, "Groceries", -3.5, -3.5, 0.0, -3.5, false, ""), card)
    }

    @Test
    fun anOldDocumentWithIntIdsAndNoOptionalKeysStillReads() {
        // Firestore hands 32-bit numbers back as Int, and old documents miss the optional keys.
        val old = hashMapOf<String, Any>(
            "transactionId" to 5, "walletId" to 2, "currencyType" to "ADA", "amount" to 3,
            "nativeAmount" to 1.5, "date" to stamp(swapDate),
        )
        val data = TransactionData.fromTransaction(Transaction.fromDb(old))
        assertEquals(5, data.transactionId)
        assertEquals(2, data.walletId)
        assertEquals("", data.description)
        assertEquals(3.0, data.amount, 0.0)
        assertEquals(0.0, data.amountBonus, 0.0)
        assertEquals(TransactionType.STRING, data.transactionType)
        assertEquals("", data.transHash)
        val wallet = WalletData.fromWallet(CDCWallet.fromDb(hashMapOf<String, Any>("walletId" to 2, "currencyType" to "ADA")))
        assertEquals(WalletData(2, "ADA", 0.0, 0.0, 0.0, 0.0, false, ""), wallet)
        assertEquals(0, CDCWallet.fromDb(hashMapOf<String, Any>()).transactions.size)
    }

    @Test
    fun aRowWithoutADateRestoresAsTheEpoch() {
        val data = TransactionData.fromTransaction(Transaction.fromDb(hashMapOf<String, Any>("transactionId" to 1)))
        assertEquals(Date(0), data.date)
    }

    @Test
    fun theDateConverterReadsItsThreeFormsInTheDeviceZone() {
        val previous = TimeZone.getDefault()
        val previousLocale = Locale.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Vienna"))
        Locale.setDefault(Locale.GERMANY)
        try {
            val vienna = ZoneId.of("Europe/Vienna")
            fun at(t: LocalDateTime) = Date(t.atZone(vienna).toInstant().toEpochMilli())
            assertEquals(at(LocalDateTime.of(2024, 3, 9, 14, 5, 7)), Converter.dateConverter("2024-03-09 14:05:07"))
            assertEquals(at(LocalDateTime.of(2024, 3, 9, 0, 0)), Converter.dateConverter("2024-03-09"))
            // Date.toString() form: the zone in the text wins over the device zone.
            assertEquals(
                Date(LocalDateTime.of(2026, 9, 29, 1, 43, 11).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()),
                Converter.dateConverter("Tue Sep 29 03:43:11 GMT+02:00 2026"),
            )
            assertNull(Converter.dateConverter("29.09.2026"))
            assertNull(Converter.dateConverter(null))
        } finally {
            TimeZone.setDefault(previous)
            Locale.setDefault(previousLocale)
        }
    }
}
