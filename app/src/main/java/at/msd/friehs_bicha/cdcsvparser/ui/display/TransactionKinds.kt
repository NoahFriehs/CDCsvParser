package at.msd.friehs_bicha.cdcsvparser.ui.display

import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType

/** The localized label of a known CDC transaction kind; null for the card/unknown catch-all. */
@StringRes
fun transactionKindLabel(type: TransactionType?): Int? = when (type) {
    TransactionType.crypto_purchase -> R.string.tx_kind_crypto_purchase
    TransactionType.supercharger_deposit -> R.string.tx_kind_supercharger_deposit
    TransactionType.rewards_platform_deposit_credited -> R.string.tx_kind_rewards_platform_deposit_credited
    TransactionType.supercharger_reward_to_app_credited -> R.string.tx_kind_supercharger_reward_to_app_credited
    TransactionType.viban_purchase -> R.string.tx_kind_viban_purchase
    TransactionType.crypto_earn_program_created -> R.string.tx_kind_crypto_earn_program_created
    TransactionType.crypto_earn_interest_paid -> R.string.tx_kind_crypto_earn_interest_paid
    TransactionType.supercharger_withdrawal -> R.string.tx_kind_supercharger_withdrawal
    TransactionType.lockup_lock -> R.string.tx_kind_lockup_lock
    TransactionType.crypto_withdrawal -> R.string.tx_kind_crypto_withdrawal
    TransactionType.crypto_deposit -> R.string.tx_kind_crypto_deposit
    TransactionType.crypto_transfer -> R.string.tx_kind_crypto_transfer
    TransactionType.referral_card_cashback -> R.string.tx_kind_referral_card_cashback
    TransactionType.reimbursement -> R.string.tx_kind_reimbursement
    TransactionType.card_cashback_reverted -> R.string.tx_kind_card_cashback_reverted
    TransactionType.crypto_earn_program_withdrawn -> R.string.tx_kind_crypto_earn_program_withdrawn
    TransactionType.admin_wallet_credited -> R.string.tx_kind_admin_wallet_credited
    TransactionType.crypto_wallet_swap_credited -> R.string.tx_kind_crypto_wallet_swap_credited
    TransactionType.crypto_wallet_swap_debited -> R.string.tx_kind_crypto_wallet_swap_debited
    TransactionType.dust_conversion_credited -> R.string.tx_kind_dust_conversion_credited
    TransactionType.dust_conversion_debited -> R.string.tx_kind_dust_conversion_debited
    TransactionType.crypto_viban_exchange -> R.string.tx_kind_crypto_viban_exchange
    TransactionType.crypto_airdrop_credited -> R.string.tx_kind_crypto_airdrop_credited
    TransactionType.crypto_bounty_credited -> R.string.tx_kind_crypto_bounty_credited
    TransactionType.crypto_gift_received -> R.string.tx_kind_crypto_gift_received
    TransactionType.stock_split -> R.string.tx_kind_stock_split
    TransactionType.STRING, TransactionType.NONE, null -> null
}

/**
 * The label for one row: the core books every buy as a crypto purchase
 * and a sale as a negative one, so a security (ISIN) row and a sale need
 * their own words.
 */
fun transactionLabel(type: TransactionType?, currency: String, amount: Double, description: String): Int? {
    if (type != TransactionType.crypto_purchase) return transactionKindLabel(type)
    if (Securities.isIsin(currency)) {
        return when {
            amount < 0 -> R.string.tx_kind_security_sell
            SAVINGS_PLAN.any { description.startsWith(it) } -> R.string.tx_kind_savings_plan
            else -> R.string.tx_kind_security_buy
        }
    }
    // The cash side of a trade carries the trade's kind: cash paid out is
    // a purchase, cash coming in the proceeds of a sale.
    if (currency == "EUR") return if (amount < 0) R.string.tx_kind_crypto_purchase else R.string.tx_kind_crypto_sale
    return if (amount < 0) R.string.tx_kind_crypto_sale else R.string.tx_kind_crypto_purchase
}

/**
 * The row's title label: its kind, else - outside the card rows, whose
 * merchant leads - the direction (Credit / Debit), so no exchange row is
 * titled by its wallet name or a raw type string. null = card / no amount.
 */
@StringRes
fun rowKindLabel(type: TransactionType?, currency: String, amount: Double, description: String, isCard: Boolean): Int? =
    transactionLabel(type, currency, amount, description) ?: when {
        isCard || amount == 0.0 -> null
        amount > 0 -> R.string.transaction_type_credit
        else -> R.string.transaction_type_debit
    }

/** How the broker exports name a savings-plan execution (en / de). */
private val SAVINGS_PLAN = listOf("Savings plan", "Sparplan")

/** Fallback for a kind without a label: "crypto_earn_thing" -> "Crypto earn thing". */
fun titleCaseKind(raw: String): String =
    raw.replace('_', ' ').trim().replaceFirstChar { it.uppercaseChar() }
