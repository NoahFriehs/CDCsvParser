package at.msd.friehs_bicha.cdcsvparser.wallet

import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import java.io.Serializable
import java.math.BigDecimal

/**
 * Represents a CroCardWallet object
 */
class CroCardWallet(
    currencyType: String,
    amount: BigDecimal?,
    var transactionType: String?,
) : Wallet(currencyType, amount, amount), Serializable {
    constructor(
        walletID: Long,
        currencyType: String,
        amount: Double?,
        amountBonus: Double?,
        moneySpent: Double,
        outsideWallet: Boolean,
        transactions: MutableList<CroCardTransaction?>,
        transactionType: String?
    ) : this(
        currencyType,
        amount?.let { BigDecimal(it) },
        currencyType,
    ) {
        this.walletId = walletID.toInt()
        this.currencyType = currencyType
        this.transactionType = transactionType
        amount?.let { this.amount = BigDecimal(it) }
        amountBonus?.let { this.amountBonus = BigDecimal(it) }
        this.moneySpent = BigDecimal(moneySpent)
        // The caller's list itself, not a copy; only card transactions go in.
        @Suppress("UNCHECKED_CAST")
        val shared = transactions as MutableList<Transaction?>
        this.transactions = shared
        this.isOutsideWallet = outsideWallet
    }

    constructor(walletData: WalletData) : this(
        walletData.currencyType,
        BigDecimal(walletData.balance),
        walletData.currencyType,
    ) {
        this.walletId = walletData.walletId
        this.currencyType = walletData.currencyType
        this.transactionType = walletData.currencyType
        this.amount = BigDecimal(walletData.balance)
        this.amountBonus = BigDecimal(walletData.bonusBalance)
        this.moneySpent = BigDecimal(walletData.moneySpent)
        this.isOutsideWallet = walletData.isOutsideWallet
    }

    override val isCard: Boolean get() = true

    override fun getTypeString(): String {
        return transactionType!!
    }

    companion object {
        /**
         * Converts a HashMap<String, *> to a CroCardWallet object
         *
         * @param wallet
         * @return
         */
        fun fromDb(wallet: HashMap<String, *>): CroCardWallet {
            // Firestore returns 32-bit integers as Int, so all number casts go
            // through Number instead of a hard as-Long cast.
            val walletId = (wallet["walletId"] as? Number)?.toLong() ?: 0L
            val currencyType = wallet["currencyType"] as? String ?: ""
            val amount = (wallet["amount"] as? Number)?.toDouble() ?: 0.0
            val amountBonus = (wallet["amountBonus"] as? Number)?.toDouble() ?: 0.0
            val moneySpent = (wallet["moneySpent"] as? Number)?.toDouble() ?: 0.0
            val isOutsideWallet = wallet["outsideWallet"] as? Boolean ?: false
            val transactionType = wallet["transactionType"] as? String ?: ""

            @Suppress("UNCHECKED_CAST") // Firestore list of maps: the generics are erased
            val transactionsList =
                wallet["transactions"] as MutableList<java.util.HashMap<String, *>?>?
            val transactions = ArrayList<CroCardTransaction?>()

            transactionsList?.forEach { transactionMap ->
                transactionMap?.let {
                    transactions.add(CroCardTransaction.fromDb(it))
                }
            }

            return CroCardWallet(
                walletId,
                currencyType,
                amount,
                amountBonus,
                moneySpent,
                isOutsideWallet,
                transactions,
                transactionType
            )
        }
    }
}