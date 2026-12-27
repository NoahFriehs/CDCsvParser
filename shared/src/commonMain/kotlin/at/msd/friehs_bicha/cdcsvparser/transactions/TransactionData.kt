package at.msd.friehs_bicha.cdcsvparser.transactions

import at.msd.friehs_bicha.cdcsvparser.app.DAY_SECOND
import at.msd.friehs_bicha.cdcsvparser.util.Converter.doubleToStringConverter
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.DateTimeFormat

class TransactionData(
    var transactionId: Int = 0,
    var description: String = "",
    var walletId: Int = 0,
    var fromWalletId: Int = 0,
    var currencyType: String = "",
    var amount: Double = 0.0,
    var nativeAmount: Double = 0.0,
    var amountBonus: Double = 0.0,
    var transactionType: TransactionType = TransactionType.STRING,
    var date: LocalDateTime? = null,
) {
    var transactionTypeString: String = ""
    var transHash: String = ""
    var toCurrency: String = ""
    var toAmount: Double = 0.0
    var isOutsideTransaction = false
    var notes: String = ""

    /** Which export the row came from (the core's RowSource tag); "" = unknown. */
    var source: String = ""

    /** A bank row's counterparty and account, the core's `iban=…|mandate=…` pairs; "" = none. */
    var party: String = ""

    /** Where the money or asset sits, as the core derives it (a [toXml] row does not hold it); "" = not said. */
    var depot: String = ""

    fun toXml(): String {
        val formattedDate = STORAGE_DATE.format(requireNotNull(date) { "transaction $transactionId has no date" })
        return RowXml.write(
            "TransactionData",
            listOf(
                "transactionId" to transactionId.toString(),
                "description" to description,
                "walletId" to walletId.toString(),
                "fromWalletId" to fromWalletId.toString(),
                "currencyType" to currencyType,
                "toCurrencyType" to toCurrency,
                "amount" to number(amount),
                "toAmount" to number(toAmount),
                "nativeAmount" to number(nativeAmount),
                "amountBonus" to number(amountBonus),
                "tTO" to transactionType.ordinal.toString(),
                "tTS" to transactionTypeString,
                "transactionHash" to transHash,
                "outTx" to isOutsideTransaction.toString(),
                "notes" to notes,
                "source" to source,
                "party" to party,
                "transactionDate" to formattedDate,
            ),
        )
    }

    private fun number(value: Double): String = requireNotNull(doubleToStringConverter(value)) { "amount $value not writable" }

    fun fromXml(xml: String) = RowXml.read(xml) { tag, text ->
        when (tag) {
            "transactionId" -> transactionId = text.toInt()
            "description" -> description = text
            "walletId" -> walletId = text.toInt()
            "fromWalletId" -> fromWalletId = text.toInt()
            "transactionDate" -> date = LocalDateTime.parse(text, STORAGE_DATE)
            "currencyType" -> currencyType = text
            "toCurrencyType" -> toCurrency = text
            "amount" -> amount = text.toDouble()
            "toAmount" -> toAmount = text.toDouble()
            "nativeAmount" -> nativeAmount = text.toDouble()
            "amountBonus" -> amountBonus = text.toDouble()
            "tTO" -> transactionType = fromOrdinal(text.toInt())
            "tTS" -> transactionTypeString = text
            "transactionHash" -> transHash = text
            "outTx" -> isOutsideTransaction = text.toBoolean()
            "notes" -> notes = text
            "source" -> source = text
            "party" -> party = text
            "depot" -> depot = text
        }
    }

    companion object {
        /** The stored "transactionDate" text (a storage format, not a display one). */
        val STORAGE_DATE: DateTimeFormat<LocalDateTime> = DAY_SECOND

        fun fromTransaction(transaction: Transaction): TransactionData =
            TransactionData(
                transaction.transactionId,
                transaction.description,
                transaction.walletId,
                transaction.fromWalletId,
                transaction.currencyType,
                transaction.amount.toDouble(),
                transaction.nativeAmount.toDouble(),
                transaction.amountBonus?.toDouble() ?: 0.0,
                transaction.transactionType ?: TransactionType.STRING,
                transaction.date,
            ).apply {
                // The core reads the source from the hash prefix, a sale's
                // proceeds from the to-side and a card row's merchant from
                // its type text: a restored row must keep them.
                transHash = transaction.transHash.orEmpty()
                toCurrency = transaction.toCurrency.orEmpty()
                toAmount = transaction.toAmount?.toDouble() ?: 0.0
                isOutsideTransaction = transaction.isOutsideTransaction
                notes = transaction.notes
                source = transaction.source
                if (transaction.isCard) transactionTypeString = transaction.transactionTypeString
            }
    }
}
