package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.MappingTarget
import at.msd.friehs_bicha.cdcsvparser.app.RowKind
import at.msd.friehs_bicha.cdcsvparser.app.SignMode
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.draftBack
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.draftOf
import kotlin.test.Test
import kotlin.test.assertEquals

/** The mapping editor's edits over a rotation. */
class MappingDraftTest {

    private val lines = listOf("Wann;Wieviel;Wofuer;Bei", "2026-03-01;-12,50;Kaffee;Testladen", "2026-03-02;-8,00;Brot;Testladen")
    private val initial = MappingGuess.guess(lines, "u1766601230000", "Own CSV")

    @Test
    fun theEditsComeBack() {
        for (name in listOf("Own CSVZZ", "")) {
            val edited = initial.copy(name = name, headerRows = 1, columns = mapOf("date" to "Wann", "amount" to "Wieviel"))
            assertEquals(edited, draftBack(draftOf(edited), initial))
        }
    }

    @Test
    fun everyChoiceComesBack() {
        val choices = MappingTarget.entries.map { initial.withTarget(it) } +
            SignMode.entries.map { initial.copy(sign = it) } +
            RowKind.entries.map { initial.copy(defaultKind = it, kinds = listOf("Kauf" to it)) } +
            listOf(',', '.', null).map { initial.copy(decimal = it) } +
            listOf(';', ',', '\t', '|').map { initial.copy(delimiter = it) }
        for (choice in choices) assertEquals(choice, draftBack(draftOf(choice), initial))
    }

    @Test
    fun anotherProfilesDraftOrABrokenOneGivesTheInitialOne() {
        assertEquals(initial, draftBack(draftOf(MappingProfile(id = "u2", name = "Other")), initial))
        assertEquals(initial, draftBack(listOf("MP;broken", "x"), initial))
    }
}
