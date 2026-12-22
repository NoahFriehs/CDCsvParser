package at.msd.friehs_bicha.cdcsvparser.wallet

import kotlin.test.Test
import kotlin.test.assertEquals

class WalletXmlTest {

    /** As the core prints a wallet: tab indentation, all five entities escaped, an empty value as `<x/>`. */
    private fun corePrint(name: String) =
        "<WalletData>\n\t<walletId>7</walletId>\n\t<currencyType>$name</currencyType>\n\t<balance>-12.500000</balance>\n\t" +
            "<nativeBalance>-12.500000</nativeBalance>\n\t<bonusBalance>0.000000</bonusBalance>\n\t" +
            "<moneySpent>12.500000</moneySpent>\n\t<isOutsideWallet>true</isOutsideWallet>\n\t<notes/>\n</WalletData>\n\n"

    @Test
    fun aMerchantNameIsReadDecoded() {
        val read = WalletXmlSerializer().deserializeFromXml(corePrint("McDonald&apos;s &amp; &quot;Co&quot; &lt;AT&gt;"))
        assertEquals("McDonald's & \"Co\" <AT>", read.currencyType)
    }

    @Test
    fun everyFieldIsRead() {
        assertEquals(
            WalletData(7, "BTC", -12.5, -12.5, 0.0, 12.5, true, ""),
            WalletXmlSerializer().deserializeFromXml(corePrint("BTC")),
        )
    }
}
