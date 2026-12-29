package at.msd.friehs_bicha.cdcsvparser.transactions

import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import kotlinx.datetime.LocalDateTime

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
    val amount: Double,
    val nativeAmount: Double,
    val amountBonus: Double? = null,
    val transactionType: TransactionType?,
    val transHash: String? = null,
    val toCurrency: String? = null,
    val toAmount: Double? = null,
    val isOutsideTransaction: Boolean = false,
    val notes: String = "",
    /** Which export the row came from (the core's RowSource tag); "" = unknown. */
    val source: String = "",
    /** A card row: its type is the merchant text in [transactionTypeString], not [transactionType]. */
    val isCard: Boolean = false,
    /** The card row's merchant / category text; "" for other rows. */
    val transactionTypeString: String = "",
    /**
     * A bank row's EUR value: its amount, or for a row in another currency
     * the value the core converted at its day's rate; null = no rate yet,
     * and null for every row that is no bank row.
     */
    val bankEur: Double? = null,
    /** Who a bank row paid or was paid by; "" = the statement names nobody. */
    val partner: String = "",
    /** The exchange, broker or wallet the row belongs to, whichever file told of it; "" = not known (a card or bank row). */
    val depot: String = "",
    /**
     * The KESt a flatex note took from the account for an accumulating fund
     * (EUR, positive); 0 for any other row. The row itself moves nothing.
     */
    val fundTax: Double = 0.0,
) {

    /**
     * [description] with the [partner] in front: a bank's own text can name
     * nobody ("George-Transfer"). A text that holds the name stays as it is.
     */
    val shownDescription: String
        get() {
            if (transHash?.startsWith("manual:") == true) return manualText(description)
            fun folded(s: String) = s.lowercase().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
            return when {
                partner.isEmpty() || folded(partner) in folded(description) -> description
                description.isEmpty() -> partner
                else -> "$partner \u00b7 $description"
            }
        }


    /** A row of a bank account (it rides the card ledger). */
    val isBank: Boolean get() = source == BANK_SOURCE

    /** A Curve payment: booked positive, where every other card's payment is negative. */
    val isCurve: Boolean get() = isCard && source == CURVE_SOURCE

    /** [amount] with the sign every card shares: money spent is negative. */
    val shownAmount: Double get() = if (isCurve) -amount else amount

    /** A bank row in another currency (its [amount] is no EUR). */
    val isForeignBankRow: Boolean get() = source == BANK_SOURCE && currencyType != "EUR"

    /**
     * The coin given in a coin-to-coin swap, "" for any other row. A swap is
     * one row: its own coin arrived, the to-side is what went.
     */
    val swappedFrom: String
        get() {
            val given = toCurrency.orEmpty()
            val swap = !isCard && transactionType == TransactionType.STRING && amount > 0.0 && (toAmount ?: 0.0) > 0.0 &&
                given.isNotEmpty() && !FiatCash.isFiat(given) && !FiatCash.isFiat(currencyType)
            return if (swap) given else ""
        }

    /** The coin or security a cash row bought ("EUR -> BTC", booked under the cash), "" for any other row. */
    val bought: String
        get() = toCurrency.orEmpty().takeIf { !isCard && it.isNotEmpty() && !FiatCash.isFiat(it) && FiatCash.isFiat(currencyType) && (toAmount ?: 0.0) > 0.0 }.orEmpty()

    /** The type as shown: a card row's merchant text, else the type constant. */
    fun getTxTypeString(): String = if (isCard) transactionTypeString else transactionType.toString()

    companion object {

        private const val BANK_SOURCE = "bank"
        private const val CURVE_SOURCE = "curve"
        private const val FUND_TAX_TAG = "flx:tax:"
        private const val TAX_NOTE = " | KESt: "

        /** A row from the core's XML; card rows are typed by their text only. */
        fun fromData(data: TransactionData, isCard: Boolean = false): Transaction = Transaction(
            transactionId = data.transactionId,
            description = data.description,
            walletId = data.walletId,
            fromWalletId = data.fromWalletId,
            date = data.date,
            currencyType = data.currencyType,
            amount = data.amount,
            nativeAmount = data.nativeAmount,
            amountBonus = data.amountBonus,
            transactionType = if (isCard) TransactionType.STRING else data.transactionType,
            transHash = data.transHash,
            toCurrency = data.toCurrency,
            toAmount = data.toAmount,
            isOutsideTransaction = data.isOutsideTransaction,
            // A card row's own tag matters only for a bank account's rows (they ride the card ledger)
            // and for Curve's sign.
            source = if (isCard && data.source != BANK_SOURCE && data.source != CURVE_SOURCE) "" else data.source,
            isCard = isCard,
            transactionTypeString = if (isCard) data.transactionTypeString else "",
            bankEur = when {
                !isCard || data.source != BANK_SOURCE -> null
                data.currencyType == "EUR" -> data.amount
                // The core's mark of a converted row: "EUR (USD -20)".
                data.notes.startsWith("EUR (") -> data.nativeAmount
                else -> null
            },
            partner = if (isCard && data.source == BANK_SOURCE) partnerOf(data.party) else "",
            depot = if (isCard) "" else data.depot,
            // The core keeps the tax in the notes: "EUR | KESt: 36.01".
            fundTax = if (isCard || !data.transHash.startsWith(FUND_TAX_TAG)) 0.0
            else data.notes.substringAfter(TAX_NOTE, "").substringBefore(" | ").toDoubleOrNull() ?: 0.0,
        )

        /** The name in the core's `iban=…|name=…` pairs, whose values are escaped with %XX. */
        private fun partnerOf(party: String): String =
            party.split('|').firstOrNull { it.startsWith(NAME) }?.let { MappingProfile.decode(it.substring(NAME.length)).trim() }.orEmpty()

        private const val NAME = "name="
    }
}

/**
 * What the user wrote to a manual row: the core puts "Manual: " before the note, and the
 * entry's type (in English) where there is none. The row's kind says the type already.
 */
internal fun manualText(description: String): String =
    description.removePrefix("Manual: ").takeIf { it !in MANUAL_TYPES }.orEmpty()

private val MANUAL_TYPES = setOf("BUY", "SELL", "REWARD", "TRANSFER_IN", "TRANSFER_OUT")
