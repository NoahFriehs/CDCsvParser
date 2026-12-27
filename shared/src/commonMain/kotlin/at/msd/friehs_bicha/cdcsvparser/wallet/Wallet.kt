package at.msd.friehs_bicha.cdcsvparser.wallet

import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction

/**
 * One wallet as the core posts it, or as an older cloud document
 * restores it (`CloudModel.kt`).
 */
class Wallet(
    val walletId: Int,
    val currencyType: String,
    val amount: Double,
    val amountBonus: Double = 0.0,
    val moneySpent: Double = 0.0,
    val isOutsideWallet: Boolean = false,
    /** A card category wallet: EUR-denominated, named by its category. */
    val isCard: Boolean = false,
    /** The shown name: a card wallet's category, else the currency. */
    val typeString: String = currencyType,
    /** The cost swaps and coin migrations carried in, EUR. */
    val swappedInEur: Double = 0.0,
    /**
     * A bank account's balance from the core, EUR: on the balance the user
     * knows, where the rows alone miss what was there before the statement.
     * null = no bank account. Also the cash the user entered at a broker, a
     * wallet without rows.
     */
    val bankBalanceEur: Double? = null,
) {

    /**
     * The wallet's rows. Mutable because the post attaches them after the
     * wallets exist (the incomplete-history note needs the wallets first).
     */
    val transactions: MutableList<Transaction> = ArrayList()

    companion object {

        /** A wallet from the core's XML. */
        fun fromData(data: WalletData, isCard: Boolean = false, swappedInEur: Double = 0.0, bankBalanceEur: Double? = null): Wallet = Wallet(
            walletId = data.walletId,
            currencyType = data.currencyType,
            amount = data.balance,
            amountBonus = data.bonusBalance,
            moneySpent = data.moneySpent,
            isOutsideWallet = data.isOutsideWallet,
            isCard = isCard,
            swappedInEur = swappedInEur,
            bankBalanceEur = bankBalanceEur,
        )
    }
}

/** Whether [tx] is one of [wallet]'s rows: the coin's page, its row count and its trade markers read the same ones. */
fun isRowOf(tx: Transaction, wallet: Wallet): Boolean = tx.walletId == wallet.walletId ||
    // The core names one wallet per row; a sale, a buy from cash and a swap move two.
    !tx.isCard && !wallet.isCard && !wallet.isOutsideWallet &&
    (tx.currencyType == wallet.currencyType || tx.toCurrency == wallet.currencyType)

/** Without the outside wallets, the other side of coins moved in or out. */
fun List<Wallet>.held(): List<Wallet> = filterNot { it.isOutsideWallet }
