package at.msd.friehs_bicha.cdcsvparser.transactions

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog

/**
 * All different TransactionTypes
 */
enum class TransactionType {
    crypto_purchase,  //Purchase of crypto
    supercharger_deposit,  //Deposit to supercharger
    rewards_platform_deposit_credited,  //Reward from missions
    supercharger_reward_to_app_credited,  //Reward from supercharger
    viban_purchase,  //Purchase of crypto
    crypto_earn_program_created,  //Deposit to earn
    crypto_earn_interest_paid,  //Earn interest
    supercharger_withdrawal,  //Withdrawal from supercharger
    lockup_lock,  //lock for stake
    crypto_withdrawal,  //withdrawal
    crypto_deposit,
    crypto_transfer,  //Non-taxable transfers (BlockPit)
    referral_card_cashback,  //Card Cashback
    reimbursement,  //Money back for Spotify
    card_cashback_reverted,  //Cashbackreverted
    crypto_earn_program_withdrawn,  //Withdraw from earn
    admin_wallet_credited,  //Free money from fork
    crypto_wallet_swap_credited,  //fork stuff
    crypto_wallet_swap_debited,  //fork stuff
    dust_conversion_credited,  //Dust conversion end
    dust_conversion_debited,  //Dust conversion start
    crypto_viban_exchange,  //sell
    crypto_airdrop_credited,  //Airdrop (BlockPit)
    crypto_bounty_credited,  //Bounty/Cashback (BlockPit)
    crypto_gift_received,  //Gift (BlockPit)
    STRING, //for Card und unknown things
    // The core's ordinals cross as-is: NONE keeps the slot, new kinds follow it.
    NONE,
    stock_split, //Stock split (BlockPit): new shares at no cost
}

/**
 * Convert String to TransactionType
 */
fun stringToTransactionType(str: String?): TransactionType {
    return try {
        if (str != null) {
            TransactionType.valueOf(str)
        } else {
            TransactionType.STRING
        }
    } catch (e: IllegalArgumentException) {
        FileLog.e("TransactionType", "Unknown TransactionType: $str")
        TransactionType.STRING
    }
}

fun fromOrdinal(ordinal: Int): TransactionType {
    // Out-of-range ordinals (e.g. a C++ core enum value that has no Kotlin
    // counterpart) must not crash the app.
    return TransactionType.values().getOrElse(ordinal) { TransactionType.STRING }
}