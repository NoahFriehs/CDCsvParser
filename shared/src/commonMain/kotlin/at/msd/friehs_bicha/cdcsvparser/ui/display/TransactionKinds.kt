package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.given_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.to_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_credit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_debit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_admin_wallet_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_card_cashback_reverted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_coin_swap
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_airdrop_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_bounty_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_deposit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_earn_interest_paid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_earn_program_created
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_earn_program_withdrawn
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_gift_received
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_purchase
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_sale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_transfer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_viban_exchange
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_wallet_swap_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_wallet_swap_debited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_crypto_withdrawal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_dust_conversion_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_dust_conversion_debited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_lockup_lock
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_referral_card_cashback
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_reimbursement
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_rewards_platform_deposit_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_savings_plan
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_security_buy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_security_sell
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_stock_split
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_supercharger_deposit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_supercharger_reward_to_app_credited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_supercharger_withdrawal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_tax_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_viban_purchase
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import org.jetbrains.compose.resources.StringResource

/** The localized label of a known CDC transaction kind; null for the card/unknown catch-all. */
fun transactionKindLabel(type: TransactionType?): StringResource? = when (type) {
    TransactionType.crypto_purchase -> Res.string.tx_kind_crypto_purchase
    TransactionType.supercharger_deposit -> Res.string.tx_kind_supercharger_deposit
    TransactionType.rewards_platform_deposit_credited -> Res.string.tx_kind_rewards_platform_deposit_credited
    TransactionType.supercharger_reward_to_app_credited -> Res.string.tx_kind_supercharger_reward_to_app_credited
    TransactionType.viban_purchase -> Res.string.tx_kind_viban_purchase
    TransactionType.crypto_earn_program_created -> Res.string.tx_kind_crypto_earn_program_created
    TransactionType.crypto_earn_interest_paid -> Res.string.tx_kind_crypto_earn_interest_paid
    TransactionType.supercharger_withdrawal -> Res.string.tx_kind_supercharger_withdrawal
    TransactionType.lockup_lock -> Res.string.tx_kind_lockup_lock
    TransactionType.crypto_withdrawal -> Res.string.tx_kind_crypto_withdrawal
    TransactionType.crypto_deposit -> Res.string.tx_kind_crypto_deposit
    TransactionType.crypto_transfer -> Res.string.tx_kind_crypto_transfer
    TransactionType.referral_card_cashback -> Res.string.tx_kind_referral_card_cashback
    TransactionType.reimbursement -> Res.string.tx_kind_reimbursement
    TransactionType.card_cashback_reverted -> Res.string.tx_kind_card_cashback_reverted
    TransactionType.crypto_earn_program_withdrawn -> Res.string.tx_kind_crypto_earn_program_withdrawn
    TransactionType.admin_wallet_credited -> Res.string.tx_kind_admin_wallet_credited
    TransactionType.crypto_wallet_swap_credited -> Res.string.tx_kind_crypto_wallet_swap_credited
    TransactionType.crypto_wallet_swap_debited -> Res.string.tx_kind_crypto_wallet_swap_debited
    TransactionType.dust_conversion_credited -> Res.string.tx_kind_dust_conversion_credited
    TransactionType.dust_conversion_debited -> Res.string.tx_kind_dust_conversion_debited
    TransactionType.crypto_viban_exchange -> Res.string.tx_kind_crypto_viban_exchange
    TransactionType.crypto_airdrop_credited -> Res.string.tx_kind_crypto_airdrop_credited
    TransactionType.crypto_bounty_credited -> Res.string.tx_kind_crypto_bounty_credited
    TransactionType.crypto_gift_received -> Res.string.tx_kind_crypto_gift_received
    TransactionType.stock_split -> Res.string.tx_kind_stock_split
    TransactionType.STRING, TransactionType.NONE, null -> null
}

/**
 * The label for one row: the core books every buy as a crypto purchase
 * and a sale as a negative one, so a security (ISIN) row and a sale need
 * their own words.
 */
fun transactionLabel(type: TransactionType?, currency: String, amount: Double, description: String): StringResource? {
    // The brokers' sales are booked under the exchange's kind.
    if (type == TransactionType.crypto_viban_exchange && Securities.isIsin(currency) && amount < 0) {
        return Res.string.tx_kind_security_sell
    }
    if (type != TransactionType.crypto_purchase) return transactionKindLabel(type)
    if (Securities.isIsin(currency)) {
        return when {
            amount < 0 -> Res.string.tx_kind_security_sell
            SAVINGS_PLAN.any { description.startsWith(it) } -> Res.string.tx_kind_savings_plan
            else -> Res.string.tx_kind_security_buy
        }
    }
    // The cash side of a trade carries the trade's kind: cash paid out is
    // a purchase, cash coming in the proceeds of a sale.
    if (currency == "EUR") return if (amount < 0) Res.string.tx_kind_crypto_purchase else Res.string.tx_kind_crypto_sale
    return if (amount < 0) Res.string.tx_kind_crypto_sale else Res.string.tx_kind_crypto_purchase
}

/** [tx]'s title label; a fund's tax row says so. */
fun rowKindLabel(tx: Transaction): StringResource? =
    if (tx.fundTax != 0.0) Res.string.tx_kind_tax_withheld
    else rowKindLabel(tx.transactionType, tx.currencyType, tx.shownAmount, tx.description, tx.isCard, isSwap = tx.swappedFrom.isNotEmpty())

/**
 * The row's title label: its kind, else - outside the card rows, whose
 * merchant leads - the direction (Credit / Debit), so no exchange row is
 * titled by its wallet name or a raw type string. null = card / no amount.
 */
fun rowKindLabel(
    type: TransactionType?,
    currency: String,
    amount: Double,
    description: String,
    isCard: Boolean,
    isSwap: Boolean = false,
): StringResource? =
    transactionLabel(type, currency, amount, description) ?: when {
        isCard || amount == 0.0 -> null
        isSwap -> Res.string.tx_kind_coin_swap
        amount > 0 -> Res.string.transaction_type_credit
        else -> Res.string.transaction_type_debit
    }

/**
 * The label of a row's to-side. The row's sign tells which way it went: a
 * row whose own amount arrived ([amount] > 0: a purchase, a swap) paid with
 * it, a row whose own amount left (a sale) received it.
 */
/** The amount a row's own page names: the one its list row shows. */
fun pageAmount(tx: Transaction): Double = tx.shownAmount

fun toSideLabel(amount: Double): StringResource =
    if (amount > 0.0) Res.string.given_amount else Res.string.to_amount

/** How the broker exports name a savings-plan execution (en / de). */
private val SAVINGS_PLAN = listOf("Savings plan", "Sparplan")

/** Fallback for a kind without a label: "crypto_earn_thing" -> "Crypto earn thing". */
fun titleCaseKind(raw: String): String =
    raw.replace('_', ' ').trim().replaceFirstChar { it.uppercaseChar() }
