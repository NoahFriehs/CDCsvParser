package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.category_other
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The spending categories live in the core's token table, the parser's
 * list and the label map: a token the core adds must reach all three, or
 * its rows vanish from the screen while the core still counts them.
 */
class SpendingCategoriesTest {

    @Test
    fun `the category list equals the core's token table, in order`() {
        val cpp = File("../app/src/main/cpp/SpendingCategorize.cpp").readText()
        val table = Regex("""kTokens\[]\s*=\s*\{(.*?)};""", RegexOption.DOT_MATCHES_ALL).find(cpp)?.groupValues?.get(1)
            ?: error("kTokens table not found in SpendingCategorize.cpp")
        val tokens = Regex(""""([A-Z_]+)"""").findAll(table).map { it.groupValues[1] }.toList()
        assertEquals(tokens, SpendingLines.CATEGORIES)
    }

    @Test
    fun `every category has its own label`() {
        SpendingLines.CATEGORIES.filter { it != "OTHER" }.forEach {
            assertNotEquals(it, Res.string.category_other, categoryLabelRes(it))
        }
    }
}
