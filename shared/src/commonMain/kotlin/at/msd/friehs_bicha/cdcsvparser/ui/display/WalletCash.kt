package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.core.IncompleteWalletNote
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet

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
    !wallet.isCard &&
        !wallet.isOutsideWallet &&
        !FiatCash.isFiat(wallet.currencyType) &&
        wallet.amount < 0.0

/** The flagged wallets (empty = the hint stays off on every surface). */
fun incompleteHistory(wallets: List<Wallet>): List<Wallet> =
    wallets.filter { isIncompleteHistory(it) }

/** The note-row entries in wallet-name order: name + the negative balance. */
fun incompleteHistoryNotes(wallets: List<Wallet>): List<IncompleteWalletNote> =
    incompleteHistory(wallets)
        .sortedBy { it.typeString }
        .map {
            IncompleteWalletNote(
                name = it.typeString,
                balanceText = Privacy.mask(
                    StringHelper.removeLastZeros(Fmt.number(it.amount, 5, 5, grouping = false)),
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
    val balances = wallets.filter { !it.isCard && !it.isOutsideWallet && FiatCash.isFiat(it.currencyType) }
        .groupBy { it.currencyType }
        .mapValues { (_, ws) -> ws.sumOf { it.amount.toDouble() }.coerceAtLeast(0.0) }
    var eur = 0.0
    val unrated = ArrayList<Pair<String, Double>>()
    balances.sortedByKey().forEach { (code, amount) ->
        val rate = FiatCash.eurPerUnit(code)
        when {
            rate != null -> eur += rate * amount
            amount > 0.0 -> unrated.add(code to amount)
        }
    }
    return Cash(eur, unrated)
}

/**
 * EUR value of a wallet. A bank account has the core's balance, the one the
 * net worth counts: its rows alone miss what was there before the statement.
 * A card wallet is EUR already; without the core's balance the rows in another
 * currency count at their converted value (a row without a rate is left out).
 */
fun walletValueInEur(wallet: Wallet): Double {
    if (wallet.isCard) {
        return wallet.bankBalanceEur ?: when {
            hasForeignBankRows(wallet) -> wallet.transactions.sumOf { it.bankEur ?: 0.0 }
            wallet.transactions.any { it.isCurve } -> wallet.transactions.sumOf { it.shownAmount }
            else -> wallet.amount
        }
    }
    return unitPriceEur(wallet.currencyType) * wallet.amount.toDouble()
}

/** A bank account: it rides the card ledger, but holds money instead of listing payments. */
val Wallet.isBankAccount: Boolean get() = isCard && (bankBalanceEur != null || transactions.any { it.isBank })

/** A bank account whose raw amount adds up more than one currency, or not EUR. */
fun hasForeignBankRows(wallet: Wallet): Boolean = wallet.isCard && wallet.transactions.any { it.isForeignBankRow }

/** EUR per unit: a security from the stock quotes, a coin from the crypto cache; 0 = none yet. */
fun unitPriceEur(currency: String): Double = try {
    HeldPrices.fromCache(listOf(currency))[currency] ?: 0.0
} catch (e: Exception) {
    0.0
}
