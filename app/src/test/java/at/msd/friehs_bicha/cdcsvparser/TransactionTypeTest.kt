package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.transactions.fromOrdinal
import at.msd.friehs_bicha.cdcsvparser.ui.display.titleCaseKind
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionKindLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TransactionTypeTest {

    @Test
    fun fromOrdinalInBounds() {
        assertEquals(TransactionType.values()[0], fromOrdinal(0))
        val last = TransactionType.values().size - 1
        assertEquals(TransactionType.values()[last], fromOrdinal(last))
    }

    @Test
    fun fromOrdinalOutOfBoundsFallsBackToString() {
        // The C++ enum has values (e.g. NONE) that the Kotlin enum does not:
        // the app must never crash on persisted foreign ordinals.
        assertEquals(TransactionType.STRING, fromOrdinal(-1))
        assertEquals(TransactionType.STRING, fromOrdinal(999))
    }

    @Test
    fun everyKnownKindHasALabel() {
        TransactionType.values().filter { it != TransactionType.STRING }
            .forEach { assertNotNull("no label for $it", transactionKindLabel(it)) }
        assertNull(transactionKindLabel(TransactionType.STRING))
    }

    @Test
    fun unknownKindsAreTitleCased() {
        assertEquals("Crypto earn thing", titleCaseKind("crypto_earn_thing"))
        assertEquals("Card Cashback", titleCaseKind("Card Cashback"))
    }
}
