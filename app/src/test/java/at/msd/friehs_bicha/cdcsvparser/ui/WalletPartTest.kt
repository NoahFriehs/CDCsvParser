package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.viewmodel.isCardPart
import at.msd.friehs_bicha.cdcsvparser.wallet.CDCWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class WalletPartTest {

    @Test
    fun aCardWalletOpensTheCardPart() {
        val crypto = CDCWallet(900L, "BTC", 1.0, 0.0, 10.0, false, ArrayList())
        val card = CroCardWallet("EUR", BigDecimal("12.5"), "Groceries", null)
        val wallets = listOf(crypto, card)
        assertEquals(true, isCardPart(wallets, card.walletId))
        assertEquals(false, isCardPart(wallets, crypto.walletId))
        assertNull(isCardPart(wallets, -1))
    }
}
