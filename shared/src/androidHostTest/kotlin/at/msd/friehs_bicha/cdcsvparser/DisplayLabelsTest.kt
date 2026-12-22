package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.titleCaseKind
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionKindLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The label tables: one distinct string per core token (a copy-paste slip shows two kinds alike). */
class DisplayLabelsTest {

    @Test
    fun everyTransactionKindHasItsOwnLabel() {
        val kinds = TransactionType.entries.filter { it != TransactionType.STRING && it != TransactionType.NONE }
        val labels = kinds.mapNotNull { transactionKindLabel(it) }
        assertEquals(kinds.size, labels.size)
        assertEquals(labels.size, labels.toSet().size)
        assertNull(transactionKindLabel(TransactionType.STRING))
        assertNull(transactionKindLabel(TransactionType.NONE))
        assertNull(transactionKindLabel(null))
    }

    @Test
    fun unknownKindsReadAsTitleCase() {
        assertEquals("Crypto earn thing", titleCaseKind("crypto_earn_thing"))
        assertEquals("X", titleCaseKind(" x "))
    }

    @Test
    fun everySpendingCategoryHasItsOwnLabel() {
        val labels = SpendingLines.CATEGORIES.map { categoryLabelRes(it) }
        assertEquals(labels.size, labels.toSet().size)
        assertEquals(categoryLabelRes("OTHER"), categoryLabelRes("NOT_A_TOKEN"))
    }
}
