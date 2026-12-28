package at.msd.friehs_bicha.cdcsvparser.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The user's names for depots: what is stored for a rename and for a join. */
class DepotNamesTest {

    private val names = DepotNames.shownNames(listOf("DN;kraken;Safe", "DN;Bitcoin Cold;Safe", "DN;Binance;Binance", "DN;bad"))

    @Test
    fun aJoinedDepotKnowsItsMembers() {
        assertEquals(listOf("Bitcoin Cold", "kraken"), DepotNames.members("Safe", names))
        assertEquals(listOf("Binance"), DepotNames.members("Binance", names))
    }

    @Test
    fun aRenameIsStoredForEveryMember() {
        val lines = DepotNames.linesFor(listOf("Bitcoin Cold", "kraken"), " Vault; 2 ", emptyMap())
        assertEquals(listOf("Bitcoin Cold" to "Vault; 2", "kraken" to "Vault; 2"), lines.map { l -> DepotNames.parse(l)!!.let { it.depot to it.name } })
        assertEquals(lines, DepotNames.linesFor(listOf("Bitcoin Cold", "kraken"), "Vault; 2", emptyMap()))
    }

    @Test
    fun theLabelOfAnotherDepotJoinsIt() {
        val others = mapOf("Kraken" to "kraken", "Binance" to "Binance")
        assertEquals("kraken", DepotNames.parse(DepotNames.linesFor(listOf("Bitcoin Cold"), "KRAKEN", others).single())!!.name)
        // Its own key as the name needs no entry.
        assertEquals(emptyList(), DepotNames.linesFor(listOf("kraken"), "Kraken", others))
        assertEquals(emptyList(), DepotNames.linesFor(listOf("kraken"), "  ", others))
        assertNull(DepotNames.parse("DP;x;kraken"))
    }

    @Test
    fun itsOwnNameTypedAgainTakesTheRenameBack() {
        val members = listOf("Bitcoin Cold", "kraken")   // both show as "Vault"
        assertEquals("Bitcoin Cold", DepotNames.backToItself(members, " Bitcoin Cold ", emptyMap()))
        assertEquals("Bitcoin Cold", DepotNames.parse(DepotNames.linesFor(members, "Bitcoin Cold", emptyMap()).single())!!.name)
        assertNull(DepotNames.backToItself(members, "Safe", emptyMap()))
        assertNull(DepotNames.backToItself(members, "", emptyMap()))
    }
}
