package at.msd.friehs_bicha.cdcsvparser.transactions

import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * One transaction row as the core posts it, or as an older cloud
 * document restores it (`CloudModel.kt`).
 */
class Transaction(
    val transactionId: Int,
    val description: String,
    val walletId: Int,
    val fromWalletId: Int = 0,
    /** The row time as the core holds it: local wall-clock time, no zone. */
    val date: LocalDateTime?,
    val currencyType: String,
    val amount: BigDecimal,
    val nativeAmount: BigDecimal,
    val amountBonus: BigDecimal? = null,
    val transactionType: TransactionType?,
    val transHash: String? = null,
    val toCurrency: String? = null,
    val toAmount: BigDecimal? = null,
    val isOutsideTransaction: Boolean = false,
    val notes: String = "",
    /** Which export the row came from (the core's RowSource tag); "" = unknown. */
    val source: String = "",
    /** A card row: its type is the merchant text in [transactionTypeString], not [transactionType]. */
    val isCard: Boolean = false,
    /** The card row's merchant / category text; "" for other rows. */
    val transactionTypeString: String = "",
) {

    /** The type as shown: a card row's merchant text, else the type constant. */
    fun getTxTypeString(): String = if (isCard) transactionTypeString else transactionType.toString()

    companion object {

        /** A row from the core's XML; card rows are typed by their text only. */
        fun fromData(data: TransactionData, isCard: Boolean = false): Transaction = Transaction(
            transactionId = data.transactionId,
            description = data.description,
            walletId = data.walletId,
            fromWalletId = data.fromWalletId,
            date = data.date,
            currencyType = data.currencyType,
            amount = BigDecimal(data.amount),
            nativeAmount = BigDecimal(data.nativeAmount),
            amountBonus = BigDecimal(data.amountBonus),
            transactionType = if (isCard) TransactionType.STRING else data.transactionType,
            transHash = data.transHash,
            toCurrency = data.toCurrency,
            toAmount = BigDecimal(data.toAmount),
            isOutsideTransaction = data.isOutsideTransaction,
            // A card row's own tag matters only for a bank account's rows (they ride the card ledger).
            source = if (isCard && data.source != "bank") "" else data.source,
            isCard = isCard,
            transactionTypeString = if (isCard) data.transactionTypeString else "",
        )
    }
}
