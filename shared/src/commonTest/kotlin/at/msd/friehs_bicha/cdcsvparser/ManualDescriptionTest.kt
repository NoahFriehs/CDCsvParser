package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.transactions.manualText
import kotlin.test.Test
import kotlin.test.assertEquals

class ManualDescriptionTest {

    @Test
    fun aRowWithoutANoteHasNoText() {
        // The core writes the entry's type there, in English; the row's kind says it already.
        for (type in listOf("BUY", "SELL", "REWARD", "TRANSFER_IN", "TRANSFER_OUT")) {
            assertEquals("", manualText("Manual: $type"))
        }
    }

    @Test
    fun theNoteStandsOnItsOwn() {
        assertEquals("from my brother", manualText("Manual: from my brother"))
        assertEquals("BUY the dip", manualText("Manual: BUY the dip"))
    }

    @Test
    fun aManualPaymentKeepsItsMerchant() {
        assertEquals("Cafe Central", manualText("Cafe Central"))
    }
}
