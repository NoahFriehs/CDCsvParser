package at.msd.friehs_bicha.cdcsvparser.wallet

import at.msd.friehs_bicha.cdcsvparser.transactions.RowXml
import at.msd.friehs_bicha.cdcsvparser.util.Converter.doubleToStringConverter

data class WalletData(
    var walletId: Int = 0,
    var currencyType: String = "",
    var balance: Double = 0.0,
    var nativeBalance: Double = 0.0,
    var bonusBalance: Double = 0.0,
    var moneySpent: Double = 0.0,
    var isOutsideWallet: Boolean = false,
    var notes: String = ""
) {
    companion object {
        fun fromWallet(wallet: Wallet): WalletData {
            return WalletData(
                wallet.walletId,
                wallet.currencyType,
                wallet.amount.toDouble(),
                wallet.amount.toDouble(),
                wallet.amountBonus.toDouble(),
                wallet.moneySpent.toDouble(),
                wallet.isOutsideWallet,
                ""
            )
        }
    }
}

/** The wallet XML the app and the core exchange (row texts: [RowXml]). */
class WalletXmlSerializer {

    /**
     * For a cloud restore. The texts go out as they are, not escaped: the
     * core decodes what it reads and leaves a bare '&' alone, so a name an
     * older build uploaded in its escaped form ("McDonald&apos;s") is
     * repaired on the way.
     */
    fun serializeToXml(wallet: WalletData): String {
        return buildString {
            append("<WalletData>")
            append("<walletId>${wallet.walletId}</walletId>")
            append("<currencyType>${wallet.currencyType}</currencyType>")
            append("<balance>${doubleToStringConverter(wallet.balance)}</balance>")
            append("<nativeBalance>${doubleToStringConverter(wallet.nativeBalance)}</nativeBalance>")
            append("<bonusBalance>${doubleToStringConverter(wallet.bonusBalance)}</bonusBalance>")
            append("<moneySpent>${doubleToStringConverter(wallet.moneySpent)}</moneySpent>")
            append("<isOutsideWallet>${wallet.isOutsideWallet}</isOutsideWallet>")
            append("<notes>${wallet.notes}</notes>")
            append("</WalletData>")
        }
    }

    fun deserializeFromXml(xml: String): WalletData {
        val wallet = WalletData()
        RowXml.read(xml) { tag, value ->
            when (tag) {
                "walletId" -> wallet.walletId = value.toInt()
                "currencyType" -> wallet.currencyType = value
                "balance" -> wallet.balance = value.toDouble()
                "nativeBalance" -> wallet.nativeBalance = value.toDouble()
                "bonusBalance" -> wallet.bonusBalance = value.toDouble()
                "moneySpent" -> wallet.moneySpent = value.toDouble()
                "isOutsideWallet" -> wallet.isOutsideWallet = value.toBoolean()
                "notes" -> wallet.notes = value
            }
        }
        return wallet
    }
}
