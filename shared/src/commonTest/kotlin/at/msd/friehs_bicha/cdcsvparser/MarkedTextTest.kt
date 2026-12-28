package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.ui.text.font.FontWeight
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.markedText
import kotlin.test.Test
import kotlin.test.assertEquals

/** Models write bold and headings although they are asked for plain text. */
class MarkedTextTest {

    private fun bold(text: String): List<String> = markedText(text).let { t ->
        t.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }.map { t.text.substring(it.start, it.end) }
    }

    @Test
    fun boldLosesItsAsterisks() {
        val answer = "2025: **3.142,25 €** gespart,\n- davon **6.590,84 €** investiert"
        assertEquals("2025: 3.142,25 € gespart,\n- davon 6.590,84 € investiert", markedText(answer).text)
        assertEquals(listOf("3.142,25 €", "6.590,84 €"), bold(answer))
    }

    @Test
    fun aHeadingIsBoldWithoutItsSigns() {
        assertEquals("Details\nText", markedText("### Details\nText").text)
        assertEquals(listOf("Details"), bold("### Details\nText"))
        assertEquals(listOf("Stand"), bold("## **Stand**"))
    }

    @Test
    fun whatIsNoMarkStays() {
        // A half-written answer, a product, a hash without a heading.
        listOf("Stand: **3.1", "2 ** 3 ** 4", "#1 Shop", "a * b", "").forEach { assertEquals(it, markedText(it).text) }
        assertEquals(emptyList(), bold("2 ** 3 ** 4"))
    }
}
