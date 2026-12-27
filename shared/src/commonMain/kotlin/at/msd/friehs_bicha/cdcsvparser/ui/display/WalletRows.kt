package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.number
import kotlinx.datetime.yearMonth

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
    // The shown percent as a number (+10.0 = "+10 %"); null = none shown.
    val percentProfit: Double?,
    val isOutside: Boolean,
    // A card "wallet" (a merchant of a card export), not a crypto holding.
    val isCard: Boolean = false,
    // A bank account: it rides the card ledger, but its balance is no spending.
    val isBank: Boolean = false,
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
) {
    /** The cash at a broker as the user entered it: no imported row stands behind it. */
    val enteredCash: Boolean get() = isBank && DepotCashLine.depotOf(currencyType) != null

    /** What the avatar's logo and tint follow. */
    val avatarKey: String get() = if (enteredCash) "EUR" else currencyType

    /** The avatar's letters: a security has its name's, everything else its currency. */
    val avatarSymbol: String get() = if (part == WalletPart.SECURITIES) (title ?: name).take(2) else avatarKey
}

/**
 * [transfer] = the priced cost of the wallet's zero-cost movements
 * (deposits, withdrawals); it joins the money spent so a coin moved in
 * counts at its value on arrival, not as pure profit.
 */
fun walletRow(wallet: Wallet, transfer: TransferCost.Cost? = null): WalletRow {
    val assetValue = walletValueInEur(wallet)
    // Summed over currencies the raw amount means nothing: such an account shows its EUR value.
    val mixed = hasForeignBankRows(wallet)
    // A Curve payment is booked with the other sign: its wallet's raw amount is not what was spent.
    val curve = wallet.isCard && wallet.transactions.any { it.isCurve }
    val isBank = wallet.isBankAccount
    val amount = if (mixed || curve || isBank) assetValue else wallet.amount
    val part = walletPartOf(wallet.currencyType, wallet.isCard, isBank)
    val holding = part == WalletPart.CRYPTO || part == WalletPart.SECURITIES
    val moved = transfer?.takeIf { holding && !wallet.isOutsideWallet }
    val costUnknown = moved != null && !moved.known
    val cost = wallet.moneySpent.toDouble() + (moved?.eur ?: 0.0)
    // Foreign cash without a cached FX rate has an unknown value, not 0 €.
    val cash = part == WalletPart.CASH && !isBank && !wallet.isOutsideWallet
    val unpriced = (holding || cash) && wallet.amount.toDouble() != 0.0 && unitPriceEur(wallet.currencyType) <= 0.0
    val priceEstimated = part == WalletPart.SECURITIES && !unpriced && StockPriceStore.isEstimated(wallet.currencyType)
    var percentProfit = assetValue / cost * 100
    if (percentProfit.isNaN()) percentProfit = 0.0
    // A sold-out position: its result against what its buys cost - against
    // the 0 value it would always read -100 %.
    val closed = holding && !wallet.isOutsideWallet && abs(wallet.amount.toDouble()) < 1e-9
    val boughtEur = if (closed) grossBuyCostEur(wallet) + wallet.swappedInEur + (moved?.inEur ?: 0.0) else 0.0
    val trend = when {
        percentProfit > 100 -> ProfitTrend.POSITIVE
        percentProfit == 100.0 || percentProfit == 0.0 -> ProfitTrend.NEUTRAL
        else -> ProfitTrend.NEGATIVE
    }
    // Without a cost (a gift, a transfer in, a reward) a percent would
    // be infinite: none is shown.
    val shownPercent = when {
        FiatCash.isFiat(wallet.currencyType) || unpriced || costUnknown -> null
        closed -> if (boughtEur > 0.0) (assetValue - cost) / boughtEur * 100 else null
        cost <= 0.0 -> null
        else -> percentProfit - 100
    }
    return WalletRow(
        walletId = wallet.walletId,
        name = wallet.typeString,
        currencyType = wallet.currencyType,
        isFiatBuffer = !wallet.isCard && FiatCash.isFiat(wallet.currencyType),
        incompleteHistory = isIncompleteHistory(wallet),
        amountText = StringHelper.formatAmountToString(amount, 5, if (mixed) "EUR" else wallet.currencyType),
        assetValueText = if (unpriced) UNKNOWN_VALUE
        else (if (priceEstimated) APPROX_PREFIX else "") + StringHelper.formatAmountToString(assetValue),
        percentText = shownPercent?.let { StringHelper.formatAmountToString(it, 2, "%", true) },
        trend = trend,
        transactionCount = wallet.transactions.count(),
        amountValue = amount,
        assetValue = assetValue,
        percentProfit = shownPercent,
        isOutside = wallet.isOutsideWallet,
        isCard = wallet.isCard,
        isBank = isBank,
        part = part,
        title = if (part == WalletPart.SECURITIES) {
            Securities.nameFrom(wallet.transactions.map { it.description })
        } else {
            null
        },
        costEur = cost,
        pnlEur = if (holding && !wallet.isOutsideWallet && !unpriced && !costUnknown) assetValue - cost else null,
        unpriced = unpriced,
        costUnknown = costUnknown,
        costEstimated = moved != null && (moved.estimated > 0 || moved.unpriced > 0),
        baselinePrice = part == WalletPart.CRYPTO && !unpriced && wallet.amount.toDouble() != 0.0 &&
            AssetValue.getInstance().isBaselinePriced(wallet.currencyType),
        priceEstimated = priceEstimated,
    )
}

/** What the wallet's buys paid, EUR: the purchases only, not its sales or rewards. */
internal fun grossBuyCostEur(wallet: Wallet): Double =
    wallet.transactions.sumOf { tx ->
        when (tx.transactionType) {
            TransactionType.crypto_purchase ->
                if (tx.currencyType == wallet.currencyType && tx.amount > 0.0 && tx.nativeAmount > 0.0) tx.nativeAmount else 0.0
            // Its own amount is the cash paid (negative); the coin is the to-side.
            TransactionType.viban_purchase -> if (tx.toCurrency == wallet.currencyType) abs(tx.nativeAmount) else 0.0
            else -> 0.0
        }
    }

/**
 * Rows eligible for the allocation donut: outside (bookkeeping) wallets,
 * zero-value rows, and the internal fiat buffer are excluded - the buffer
 * is the same exclusion the card/scope aggregates already apply.
 * Excluded rows stay visible in the wallet list; this only feeds the donut.
 */
fun donutSlices(rows: List<WalletRow>): List<WalletRow> =
    rows.filter { !it.isOutside && it.assetValue > 0 && !it.isFiatBuffer && !it.isCard }

/** How the donut names a position: a security by its short name, never by its ISIN alone. */
val WalletRow.sliceName: String get() = title?.let(Securities::shortName) ?: name

/** One position's share of the donut's total. */
data class PositionShare(val walletId: Int, val name: String, val eur: Double, val percent: Double)

/** The donut's slices as a list, biggest first; the shares add up to 100 %. */
fun positionShares(rows: List<WalletRow>): List<PositionShare> {
    val slices = donutSlices(rows).sortedByDescending { it.assetValue }
    val total = slices.sumOf { it.assetValue }
    return slices.map { PositionShare(it.walletId, it.sliceName, it.assetValue, it.assetValue / total * 100.0) }
}

enum class WalletSortKey { AMOUNT, ASSET_VALUE, PERCENT, TRANSACTIONS }

fun sortWalletRows(
    list: List<WalletRow>,
    key: WalletSortKey,
    ascending: Boolean
): List<WalletRow> {
    if (list.size <= 1) return list
    // Must match the UI labels: "amount €" sorts the EUR value, "amount
    // Asset" the raw amount in the wallet's own unit.
    val byValue: (WalletRow) -> Double? = when (key) {
        // A card merchant's value is a payment (negative in most exports): by its size.
        WalletSortKey.AMOUNT -> { it -> if (it.part == WalletPart.CARD) abs(it.assetValue) else it.assetValue }
        WalletSortKey.ASSET_VALUE -> { it -> if (it.part == WalletPart.CARD) abs(it.amountValue) else it.amountValue }
        WalletSortKey.PERCENT -> { it -> it.percentProfit }
        WalletSortKey.TRANSACTIONS -> { it -> it.transactionCount.toDouble() }
    }
    // A row without a value (no percent shown) stays last either way.
    val order = if (ascending) compareBy(nullsLast(), byValue) else compareBy<WalletRow, Double?>(nullsLast(reverseOrder()), byValue)
    return list.sortedWith(order)
}
