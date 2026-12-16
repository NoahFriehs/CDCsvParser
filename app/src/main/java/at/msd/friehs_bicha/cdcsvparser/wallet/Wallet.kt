package at.msd.friehs_bicha.cdcsvparser.wallet

import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import java.math.BigDecimal

/**
 * One wallet as the core posts it, or as an older cloud document
 * restores it (`CloudModel.kt`).
 */
class Wallet(
    val walletId: Int,
    val currencyType: String,
    val amount: BigDecimal,
    val amountBonus: BigDecimal = BigDecimal.ZERO,
    val moneySpent: BigDecimal = BigDecimal.ZERO,
    val isOutsideWallet: Boolean = false,
    /** A card category wallet: EUR-denominated, named by its category. */
    val isCard: Boolean = false,
    /** The shown name: a card wallet's category, else the currency. */
    val typeString: String = currencyType,
) {

    /**
     * The wallet's rows. Mutable because the post attaches them after the
     * wallets exist (the incomplete-history note needs the wallets first).
     */
    val transactions: MutableList<Transaction> = ArrayList()

    companion object {

        /** A wallet from the core's XML. */
        fun fromData(data: WalletData, isCard: Boolean = false): Wallet = Wallet(
            walletId = data.walletId,
            currencyType = data.currencyType,
            amount = BigDecimal(data.balance),
            amountBonus = BigDecimal(data.bonusBalance),
            moneySpent = BigDecimal(data.moneySpent),
            isOutsideWallet = data.isOutsideWallet,
            isCard = isCard,
        )
    }
}
