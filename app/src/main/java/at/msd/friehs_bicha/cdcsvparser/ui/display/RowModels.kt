package at.msd.friehs_bicha.cdcsvparser.ui.display

import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.IncompleteWalletNote
import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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
    @StringRes val kindLabel: Int? = null,
    /** The token amount (signed): the row's main figure for a coin or security. */
    val tokenSigned: Double = 0.0,
    /** A EUR row: its amount is its value, shown once. */
    val isCash: Boolean = false,
    /** The row's day; null = no date. */
    val day: LocalDate? = null,
    /** No EUR value from the export: [nativeAmount] is priced from the history ([priceRows]). */
    val needsPrice: Boolean = false,
    /** The import the row came from (the Source filter). */
    val source: RowSource = RowSource.EXCHANGE,
)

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
    val shown = if (Math.abs(eur) < 0.005) 0.0 else eur
    val text = StringHelper.formatAmountToString(shown)
    row.copy(
        nativeAmount = if (estimated && !Privacy.hidden) "≈ $text" else text,
        nativeSigned = shown,
    )
}

private val INCOME_TYPES = setOf(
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
        in INCOME_TYPES -> TransactionIcon.CREDIT
        in PURCHASE_TYPES -> TransactionIcon.PURCHASE
        "crypto_withdrawal", "crypto_wallet_swap_debited", "supercharger_withdrawal", "lockup_lock" ->
            TransactionIcon.DEBIT

        else -> TransactionIcon.OTHER
    }
}

/** A transaction's timestamp in the device locale ("8 Feb 2024, 18:19" / "08.02.2024, 18:19"). */
fun formatTransactionDate(date: Date): String = rowDateFormat().format(date)

private fun rowDateFormat(): DateFormat = DateFormats.dayTimeFormat()

private fun rowMonthFormat(): DateFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())

/**
 * [transactionRow] over a whole list with one set of date formatters (the
 * formatters are not thread-safe, so each call builds its own; building
 * them per row made a full ledger take seconds).
 */
fun transactionRows(transactions: List<Transaction>): List<TransactionRow> {
    val dateFormat = rowDateFormat()
    val monthFormat = rowMonthFormat()
    return transactions.map { transactionRow(it, dateFormat, monthFormat) }
}

fun transactionRow(transaction: Transaction): TransactionRow =
    transactionRow(transaction, rowDateFormat(), rowMonthFormat())

private fun transactionRow(transaction: Transaction, dateFormat: DateFormat, monthFormat: DateFormat): TransactionRow {
    // The export's EUR column is unsigned; the EUR amount takes the sign of
    // the token amount, so an outflow reads red in both columns.
    val tokenAmount = transaction.amount.toDouble()
    // A EUR row is its own EUR value. Any other row without an EUR column
    // (a deposit, a withdrawal) has no known value: "–", not 0 €.
    val ownValue = transaction.currencyType == "EUR" && tokenAmount != 0.0
    val isCash = transaction.currencyType == "EUR" || transaction is CroCardTransaction
    val known = ownValue || transaction.nativeAmount.signum() != 0
    // Below a cent the row shows a neutral 0 (no "-0 €", no colour).
    val native = (if (ownValue) tokenAmount else transaction.nativeAmount.toDouble()).let { eur ->
        when {
            !known || Math.abs(eur) < 0.005 -> 0.0
            tokenAmount != 0.0 -> Math.copySign(eur, tokenAmount)
            else -> eur
        }
    }
    return TransactionRow(
        id = transaction.transactionId,
        date = transaction.date?.let { dateFormat.format(it) } ?: "",
        monthKey = transaction.date?.let { monthFormat.format(it) } ?: "",
        description = transaction.description,
        currency = transaction.currencyType,
        nativeAmount = if (known) StringHelper.formatAmountToString(native) else UNKNOWN_VALUE,
        nativeSigned = native,
        // A security reads by its fund name (the trade description names
        // it), the ISIN only when it does not.
        assetAmount = StringHelper.formatAmountToString(
            tokenAmount,
            6,
            if (Securities.isIsin(transaction.currencyType)) {
                Securities.nameFrom(listOf(transaction.description))?.let(Securities::shortName)
                    ?: transaction.currencyType
            } else {
                transaction.currencyType
            },
        ),
        icon = transactionIcon(transaction.transactionType?.name),
        kindLabel = rowKindLabel(
            transaction.transactionType, transaction.currencyType, tokenAmount, transaction.description,
            transaction is CroCardTransaction,
        ),
        tokenSigned = tokenAmount,
        isCash = isCash,
        day = transaction.date?.let { it.toInstant().atZone(ZoneId.systemDefault()).toLocalDate() },
        needsPrice = !known && !isCash && tokenAmount != 0.0,
        source = rowSourceOf(transaction.transHash, transaction is CroCardTransaction, transaction.source),
    )
}

/** Wallet result trend, mapped to a color by the view (not the model). */
enum class ProfitTrend { POSITIVE, NEUTRAL, NEGATIVE }

/**
 * The list avatar text for an asset symbol: its letters and digits,
 * upper-cased, at most three ("BTC", "USDC" -> "USD"); "?" when nothing
 * is left.
 */
fun avatarLabel(symbol: String): String =
    symbol.filter { it.isLetterOrDigit() }.uppercase().take(3).ifEmpty { "?" }

/** One pre-formatted row for the wallet list, plus raw values for sorting. */
data class WalletRow(
    val walletId: Int,
    val name: String,
    // Raw currency type (the display [name] can differ for card wallets,
    // e.g. "EUR -> EUR").
    val currencyType: String,
    // The internal fiat buffer: a plain (non-card) EUR wallet. Card wallets
    // are all CroCardWallets, all denominated in fiat, and none of them is
    // the buffer, so the buffer can only be a plain Wallet with currency
    // type "EUR" - the exact exclusion the standard card/scope aggregates
    // already apply.
    val isFiatBuffer: Boolean,
    // Resolved at row-build time (see isIncompleteHistory): the row gains the
    // "incomplete history" footnote when the ledger is partial, not the
    // number itself.
    val incompleteHistory: Boolean = false,
    val amountText: String,
    val assetValueText: String,
    // Null for fiat wallets: a profit percent on a currency valued at face
    // has no meaning.
    val percentText: String?,
    val trend: ProfitTrend,
    val transactionCount: Int,
    val amountValue: Double,
    val assetValue: Double,
    val percentProfit: Double,
    val isOutside: Boolean,
    // A card "wallet" (a merchant of a card export), not a crypto holding.
    val isCard: Boolean = false,
    val part: WalletPart = WalletPart.CRYPTO,
    // The fund name for a security (its ISIN stays in [name]); null = none.
    val title: String? = null,
    // What was paid in (the wallet's "money spent"), EUR.
    val costEur: Double = 0.0,
    // Value minus cost; null where it means nothing (cash, card, outside)
    // or cannot be known yet (no price).
    val pnlEur: Double? = null,
    // A holding without any price yet: its value is unknown, not zero.
    val unpriced: Boolean = false,
    // The price history for a moved coin is still loading: the cost (and
    // with it the profit) is unknown for now, not the purchases alone.
    val costUnknown: Boolean = false,
    // A moved coin was valued at the oldest known price: cost and profit are approximate.
    val costEstimated: Boolean = false,
    // A coin with no live price by design (a namesake ticker): valued at the app's baseline price.
    val baselinePrice: Boolean = false,
    // A security priced from onvista's fallback quote (Yahoo was unavailable): an estimate.
    val priceEstimated: Boolean = false,
)

/**
 * [transfer] = the priced cost of the wallet's zero-cost movements
 * (deposits, withdrawals); it joins the money spent so a coin moved in
 * counts at its value on arrival, not as pure profit.
 */
fun walletRow(wallet: Wallet, transfer: TransferCost.Cost? = null): WalletRow {
    val assetValue = walletValueInEur(wallet)
    val part = walletPartOf(wallet.currencyType, wallet is CroCardWallet)
    val holding = part == WalletPart.CRYPTO || part == WalletPart.SECURITIES
    val moved = transfer?.takeIf { holding && !wallet.isOutsideWallet }
    val costUnknown = moved != null && !moved.known
    val cost = wallet.moneySpent.toDouble() + (moved?.eur ?: 0.0)
    // Foreign cash without a cached FX rate has an unknown value, not 0 €.
    val cash = part == WalletPart.CASH && !wallet.isOutsideWallet
    val unpriced = (holding || cash) && wallet.amount.toDouble() != 0.0 && unitPriceEur(wallet.currencyType) <= 0.0
    val priceEstimated = part == WalletPart.SECURITIES && !unpriced && StockPriceStore.isEstimated(wallet.currencyType)
    var percentProfit = assetValue / cost * 100
    if (percentProfit.isNaN()) percentProfit = 0.0
    // A sold-out position: its result against what its buys cost - against
    // the 0 value it would always read -100 %.
    val closed = holding && !wallet.isOutsideWallet && abs(wallet.amount.toDouble()) < 1e-9
    val boughtEur = if (closed) grossBuyCostEur(wallet) + (moved?.eur ?: 0.0) else 0.0
    val trend = when {
        percentProfit > 100 -> ProfitTrend.POSITIVE
        percentProfit == 100.0 || percentProfit == 0.0 -> ProfitTrend.NEUTRAL
        else -> ProfitTrend.NEGATIVE
    }
    return WalletRow(
        walletId = wallet.walletId,
        name = wallet.getTypeString(),
        currencyType = wallet.currencyType,
        isFiatBuffer = wallet !is CroCardWallet && FiatCash.isFiat(wallet.currencyType),
        incompleteHistory = isIncompleteHistory(wallet),
        amountText = StringHelper.formatAmountToString(wallet.amount.toDouble(), 5, wallet.currencyType),
        assetValueText = (if (priceEstimated) APPROX_PREFIX else "") + StringHelper.formatAmountToString(assetValue),
        // Without a cost (a gift, a transfer in, a reward) a percent would
        // be infinite: none is shown.
        percentText = if (FiatCash.isFiat(wallet.currencyType) || unpriced || costUnknown) {
            null
        } else if (closed) {
            if (boughtEur > 0.0) StringHelper.formatAmountToString((assetValue - cost) / boughtEur * 100, 2, "%", true) else null
        } else if (cost <= 0.0) {
            null
        } else {
            StringHelper.formatAmountToString(percentProfit - 100, 2, "%", true)
        },
        trend = trend,
        transactionCount = wallet.transactions.count(),
        amountValue = wallet.amount.toDouble(),
        assetValue = assetValue,
        percentProfit = percentProfit,
        isOutside = wallet.isOutsideWallet,
        isCard = wallet is CroCardWallet,
        part = part,
        title = if (part == WalletPart.SECURITIES) {
            Securities.nameFrom(wallet.transactions.mapNotNull { it?.description })
        } else {
            null
        },
        costEur = cost,
        pnlEur = if (holding && !wallet.isOutsideWallet && !unpriced && !costUnknown) assetValue - cost else null,
        unpriced = unpriced,
        costUnknown = costUnknown,
        costEstimated = moved != null && (moved.estimated > 0 || moved.unpriced > 0),
        baselinePrice = part == WalletPart.CRYPTO && !unpriced && wallet.amount.toDouble() != 0.0 &&
            CryptoPricesCryptoCompare.noLivePrice(wallet.currencyType),
        priceEstimated = priceEstimated,
    )
}

/** What the wallet's buys paid, EUR: the purchases only, not its sales or rewards. */
internal fun grossBuyCostEur(wallet: Wallet): Double =
    wallet.transactions.filterNotNull().sumOf { tx ->
        val buy = tx.transactionType == TransactionType.crypto_purchase ||
            tx.transactionType == TransactionType.viban_purchase
        if (buy && tx.amount.signum() > 0 && tx.nativeAmount.signum() > 0) tx.nativeAmount.toDouble() else 0.0
    }

/**
 * Incomplete-history detection: a wallet whose FINAL computed
 * balance in its own unit is negative on a held token wallet is the
 * partial-export signature - the early rows (e.g. the first purchase) are
 * missing from the export, so the debits outrun the credits. The check is
 * on the ledger as posted; no price is involved.
 * Never flagged: the internal fiat "EUR" buffer and card wallets (a
 * negative there is an overdraft, not a missing ledger - the same scope
 * rule that keeps the buffer out of the card aggregates), and outside
 * (bookkeeping) wallets: they hold the counter entry of external movements,
 * where a negative balance is normal (a complete export with plain deposits
 * lands them negative - deposits debit the outside wallet, withdrawals
 * credit it).
 */
fun isIncompleteHistory(wallet: Wallet): Boolean =
    wallet !is CroCardWallet &&
        !wallet.isOutsideWallet &&
        !FiatCash.isFiat(wallet.currencyType) &&
        wallet.amount.signum() < 0

/** The flagged wallets (empty = the hint stays off on every surface). */
fun incompleteHistory(wallets: List<Wallet>): List<Wallet> =
    wallets.filter { isIncompleteHistory(it) }

/** The note-row entries in wallet-name order: name + the negative balance. */
fun incompleteHistoryNotes(wallets: List<Wallet>): List<IncompleteWalletNote> =
    incompleteHistory(wallets)
        .sortedBy { it.getTypeString() }
        .map {
            IncompleteWalletNote(
                name = it.getTypeString(),
                balanceText = Privacy.mask(
                    StringHelper.removeLastZeros(DecimalFormat("#0.00000").format(it.amount.toDouble())),
                ),
            )
        }

/**
 * The cash on the exchange: [eur] = every currency with a rate in EUR;
 * [unrated] = the positive balances of foreign currencies without a cached
 * FX rate yet (code to amount), whose EUR value is unknown, not 0.
 */
data class Cash(val eur: Double, val unrated: List<Pair<String, Double>>)

/**
 * The cash on the exchange of every plain (non-card, non-outside) fiat
 * wallet (EUR 1:1, a foreign currency at the cached FX rate), each currency
 * clamped at 0.0 (cash spent that the export never shows arriving is no cash).
 */
fun cashOnExchange(wallets: List<Wallet>): Cash {
    val balances = wallets.filter { it !is CroCardWallet && !it.isOutsideWallet && FiatCash.isFiat(it.currencyType) }
        .groupBy { it.currencyType }
        .mapValues { (_, ws) -> ws.sumOf { it.amount.toDouble() }.coerceAtLeast(0.0) }
    var eur = 0.0
    val unrated = ArrayList<Pair<String, Double>>()
    balances.toSortedMap().forEach { (code, amount) ->
        val rate = FiatCash.eurPerUnit(code)
        when {
            rate != null -> eur += rate * amount
            amount > 0.0 -> unrated.add(code to amount)
        }
    }
    return Cash(eur, unrated)
}

/** EUR value of a wallet; card wallets are already denominated in fiat. */
fun walletValueInEur(wallet: Wallet): Double {
    if (wallet is CroCardWallet) return wallet.amount.toDouble()
    return unitPriceEur(wallet.currencyType) * wallet.amount.toDouble()
}

/** EUR per unit: a security from the stock quotes, a coin from the crypto cache; 0 = none yet. */
private fun unitPriceEur(currency: String): Double = try {
    HeldPrices.fromCache(listOf(currency))[currency] ?: 0.0
} catch (e: Exception) {
    0.0
}

/**
 * Rows eligible for the allocation donut: outside (bookkeeping) wallets,
 * zero-value rows, and the internal fiat buffer are excluded - the buffer
 * is the same exclusion the card/scope aggregates already apply.
 * Excluded rows stay visible in the wallet list; this only feeds the donut.
 */
fun donutSlices(rows: List<WalletRow>): List<WalletRow> =
    rows.filter { !it.isOutside && it.assetValue > 0 && !it.isFiatBuffer && !it.isCard }

enum class WalletSortKey { AMOUNT, ASSET_VALUE, PERCENT, TRANSACTIONS }

fun sortWalletRows(
    list: List<WalletRow>,
    key: WalletSortKey,
    ascending: Boolean
): List<WalletRow> {
    if (list.size <= 1) return list
    // Must match the UI labels: "amount €" sorts the EUR value, "amount
    // Asset" the raw amount in the wallet's own unit.
    val byValue: (WalletRow) -> Double = when (key) {
        WalletSortKey.AMOUNT -> { it -> it.assetValue }
        WalletSortKey.ASSET_VALUE -> { it -> it.amountValue }
        WalletSortKey.PERCENT -> { it -> it.percentProfit }
        WalletSortKey.TRANSACTIONS -> { it -> it.transactionCount.toDouble() }
    }
    return if (ascending) list.sortedBy(byValue) else list.sortedByDescending(byValue)
}

/**
 * The transaction hash as the detail screen shows it: the core tags Trade
 * Republic and flatex rows with their source - a statement row's tag
 * carries nothing to show, an export row's is the broker's transaction id,
 * a flatex row's the order number.
 */
fun shownTransactionHash(hash: String?): String? = when {
    hash.isNullOrBlank() || hash == "trs:" -> null
    hash.startsWith("trc:") -> hash.removePrefix("trc:").ifBlank { null }
    hash.startsWith("flx:") -> hash.removePrefix("flx:").ifBlank { null }
    else -> hash
}
