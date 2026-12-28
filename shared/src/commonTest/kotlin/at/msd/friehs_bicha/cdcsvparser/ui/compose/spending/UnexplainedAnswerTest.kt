package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate

class UnexplainedAnswerTest {
    private val day = LocalDate(2025, 1, 5)
    private val erika = FlowLines.Recipient("Erika; Muster", 2, 400.0, day, day, false, listOf("AT000000000000000081", "AT000000000000000082"))

    @Test
    fun aCategoryAnswersForTheName() {
        assertEquals(listOf("CM;c1;Erika;; Muster;OTHER"), answerLines(erika, "OTHER", null, "c1"))
    }

    @Test
    fun anAccountAnswersForEveryIban() {
        val lines = answerLines(erika, null, FlowLines.OwnUse.INVEST, "c1")
        assertEquals(erika.ibans, lines.map { FlowLines.parseOwnAccount(it)?.iban })
        assertEquals(setOf(FlowLines.OwnUse.INVEST), lines.map { FlowLines.parseOwnAccount(it)?.use }.toSet())
    }

    @Test
    fun noAnswerStoresNothing() {
        assertEquals(emptyList(), answerLines(erika, null, null, "c1"))
    }
}
