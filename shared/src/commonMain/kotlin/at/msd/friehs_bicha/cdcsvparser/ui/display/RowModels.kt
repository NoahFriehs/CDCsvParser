package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.math.abs
import kotlin.math.withSign
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.StringResource

/** Row icon family, resolved by the adapter to a drawable + tint. */
enum class TransactionIcon { CREDIT, DEBIT, PURCHASE, OTHER }

/** One pre-formatted row for the transaction list. Pure data, safe for diffing. */
data class TransactionRow(
    val id: Int,
    val date: String,
    val monthKey: String,
    val description: String,
    val currency: String,
    val nativeAmount: String,
    val nativeSigned: Double,
    val assetAmount: String,
    val icon: TransactionIcon,
    /** The kind's label (Deposit, Purchase, …); null = no known kind, the description leads. */
    val kindLabel: StringResource? = null,
    /** The token amount (signed): the row's main figure for a coin or security. */
    val tokenSigned: Double = 0.0,
    /** A EUR row: its amount is its value, shown once. */
    val isCash: Boolean = false,
    /** The row's day; null = no date. */
    val day: LocalDate? = null,
    /** No EUR value from the export: [nativeAmount] is priced from the history ([priceRows]). */
    val needsPrice: Boolean = false,
    /** The import the row came from. */
    val source: RowSource = RowSource.EXCHANGE,
    /** Where the money or asset sits (the Depot filter): the core's depot key, else the [source]'s tag. */
    val depot: String = depotKeyOf(source),
    /** The coin a swap gave, "" for any other row: the search and the asset filter find the swap by it too. */
    val swappedFrom: String = "",
    /** The coin a cash row bought ("EUR -> BTC"), "" for any other row. */
    val bought: String = "",
    /** The export has an EUR value for it. */
    val valueKnown: Boolean = true,
)

/**
 * The asset a row's amount names: a security by its fund name (the trade
 * description names it), the ISIN only when it does not.
 */
fun assetLabel(transaction: Transaction): String =
    if (Securities.isIsin(transaction.currencyType)) {
        Securities.nameFrom(listOf(transaction.description))?.let(Securities::shortName) ?: transaction.currencyType
    } else {
        transaction.currencyType
    }

/**
 * Fills the value of every row without an EUR value from the export with
 * the price history ([TransferCost.valueOne], the rule Invested uses):
 * "≈" when the day predates the history, "–" while the history is loading
 * or without any price. Display only - no aggregate reads these values.
 */
fun priceRows(
    rows: List<TransactionRow>,
    history: Map<String, List<Pair<Long, Double>>>,
    historyLoading: Boolean,
    todayPrices: Map<String, Double>,
): List<TransactionRow> = rows.map { row ->
    val day = row.day
    if (!row.needsPrice || day == null) return@map row
    val (eur, estimated) = TransferCost.valueOne(
        row.currency, day, row.tokenSigned, history, historyLoading, todayPrices,
    ) ?: return@map row
    val shown = if (abs(eur) < 0.005) 0.0 else eur
    val text = StringHelper.formatAmountToString(shown)
    row.copy(
        nativeAmount = if (estimated && !Privacy.hidden) "≈ $text" else text,
        nativeSigned = shown,
    )
}

/** Rows that add to a wallet (the CREDIT icon) - not only income: transfers in and splits too. */
private val CREDIT_TYPES = setOf(
    "crypto_deposit", "crypto_transfer", "crypto_earn_interest_paid",
    "crypto_airdrop_credited", "crypto_bounty_credited", "crypto_gift_received",
    "dust_conversion_credited", "rewards_platform_deposit_credited",
    "admin_wallet_credited", "reimbursement", "supercharger_reward_to_app_credited",
    "referral_card_cashback", "card_cashback_reverted", "stock_split",
)

private val PURCHASE_TYPES = setOf("crypto_purchase", "viban_purchase")

/** Maps a transaction type to its row icon family. */
fun transactionIcon(typeName: String?): TransactionIcon {
    return when (typeName) {
        in CREDIT_TYPES -> TransactionIcon.CREDIT
        in PURCHASE_TYPES -> TransactionIcon.PURCHASE
        "crypto_withdrawal", "crypto_wallet_swap_debited", "supercharger_withdrawal", "lockup_lock" ->
            TransactionIcon.DEBIT

        else -> TransactionIcon.OTHER
    }
}

/**
 * A transaction's timestamp in the device locale ("8 Feb 2024, 18:19" / "08.02.2024, 18:19").
 * Midnight on the dot is the core's "no time held" marker (date-only sources
 * such as bank statements): such a row shows its day only.
 */
fun formatTransactionDate(date: LocalDateTime, localeTag: String? = null): String =
    if (date.time == LocalTime(0, 0)) DateFormats.day(date.date, localeTag)
    else DateFormats.dayTime(date, localeTag)

/** [transactionRow] over a whole list (the device locale is read once). */
fun transactionRows(transactions: List<Transaction>): List<TransactionRow> {
    val localeTag = Fmt.languageTag()
    return transactions.map { transactionRow(it, localeTag) }
}

/** A row's EUR value with the sign of its amount, as the list shows it; null = the export knows none. */
internal fun rowValueEur(transaction: Transaction): Double? =
    transactionRow(transaction, "en").let { row -> row.nativeSigned.takeIf { row.valueKnown } }

fun transactionRow(transaction: Transaction): TransactionRow = transactionRow(transaction, Fmt.languageTag())

private fun transactionRow(transaction: Transaction, localeTag: String): TransactionRow {
    // The export's EUR column is unsigned; the EUR amount takes the sign of
    // the token amount, so an outflow reads red in both columns.
    val tokenAmount = transaction.shownAmount
    // A EUR row is its own EUR value. Any other row without an EUR column
    // (a deposit, a withdrawal) has no known value: "–", not 0 €.
    val ownValue = transaction.currencyType == "EUR" && tokenAmount != 0.0
    // A bank row in another currency carries that currency's amount until its day has a rate.
    val unrated = transaction.isForeignBankRow && transaction.bankEur == null
    // A fund's tax row moves no unit: the euros taken are its one figure.
    val fundTax = transaction.fundTax
    // Such a row has an amount and no EUR value: it shows both like a coin row.
    val isCash = (transaction.currencyType == "EUR" || transaction.isCard || fundTax != 0.0) && !unrated
    val known = !unrated && (ownValue || transaction.nativeAmount != 0.0 || fundTax != 0.0)
    // Below a cent the row shows a neutral 0 (no "-0 €", no colour).
    val native = (if (fundTax != 0.0) -fundTax else if (ownValue) tokenAmount else transaction.nativeAmount.toDouble()).let { eur ->
        when {
            !known || abs(eur) < 0.005 -> 0.0
            tokenAmount != 0.0 -> eur.withSign(tokenAmount)
            else -> eur
        }
    }
    val source = rowSourceOf(transaction.transHash, transaction.isCard, transaction.source)
    return TransactionRow(
        id = transaction.transactionId,
        date = transaction.date?.let { formatTransactionDate(it, localeTag) } ?: "",
        monthKey = transaction.date?.let { DateFormats.month(it.date.yearMonth, localeTag) } ?: "",
        description = transaction.shownDescription,
        currency = transaction.currencyType,
        nativeAmount = if (known) StringHelper.formatAmountToString(native) else UNKNOWN_VALUE,
        nativeSigned = native,
        assetAmount = StringHelper.formatAmountToString(tokenAmount, 6, assetLabel(transaction)),
        icon = transactionIcon(transaction.transactionType?.name),
        kindLabel = rowKindLabel(transaction),
        tokenSigned = tokenAmount,
        isCash = isCash,
        day = transaction.date?.date,
        needsPrice = !known && !isCash && !unrated && tokenAmount != 0.0,
        source = source,
        depot = transaction.depot.ifEmpty { depotKeyOf(source) },
        swappedFrom = transaction.swappedFrom,
        bought = transaction.bought,
        valueKnown = known,
    )
}

/**
 * The transaction hash as the detail screen shows it: the core tags Trade
 * Republic and flatex rows with their source - a statement row's tag
 * carries nothing to show, an export row's is the broker's transaction id,
 * a flatex row's the order number.
 */
fun shownTransactionHash(hash: String?, isCard: Boolean = false): String? = when {
    hash.isNullOrBlank() || hash == "trs:" -> null
    hash.startsWith("krl:") || hash.startsWith("bpa:") -> hash.substring(4).ifBlank { null }
    // "mp:<profile>:<KIND>[:<the file's own id>]"
    hash.startsWith("mp:") || hash.startsWith("mpd:") -> hash.split(':', limit = 4).getOrNull(3)?.ifBlank { null }
    hash.startsWith("trc:") -> hash.removePrefix("trc:").ifBlank { null }
    hash.startsWith("flx:") -> hash.removePrefix("flx:").removePrefix("tax:").ifBlank { null }
    // A Curve row keeps the card there.
    isCard && !hash.startsWith("manual:") -> null
    else -> hash
}
