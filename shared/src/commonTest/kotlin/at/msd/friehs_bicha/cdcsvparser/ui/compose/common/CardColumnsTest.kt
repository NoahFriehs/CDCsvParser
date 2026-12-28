package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class CardColumnsTest {
    @Test
    fun theWidthDecidesHowManyStandBesideEachOther() {
        assertEquals(listOf(1, 1, 2, 2, 3), listOf(360, 899, 900, 1499, 1500).map { cardColumnCount(it.dp) })
    }

    @Test
    fun aCardGoesWhereTheColumnEndsFirst() {
        assertContentEquals(intArrayOf(0, 1, 1, 0), cardColumnsOf(listOf(300, 100, 250, 50), columns = 2, gap = 10))
        // An empty card takes no room.
        assertContentEquals(intArrayOf(0, 0, 1), cardColumnsOf(listOf(0, 100, 100), columns = 2, gap = 10))
    }

    @Test
    fun aCardThatOpensLeavesTheOthersWhereTheyAre() {
        val before = cardColumnsOf(listOf(100, 110, 100, 100), columns = 2, gap = 0)
        assertContentEquals(intArrayOf(0, 1, 0, 1), before)
        // Sorted anew the third card would change sides.
        assertContentEquals(before, keptColumns(before, listOf(150, 110, 100, 100), columns = 2, gap = 0))
        assertContentEquals(intArrayOf(0, 1, 1, 1), keptColumns(before, listOf(900, 110, 400, 100), columns = 2, gap = 0))
    }

    @Test
    fun anotherSetOrWidthSortsAnew() {
        val before = intArrayOf(1, 1, 0)
        assertContentEquals(intArrayOf(0, 1), keptColumns(before, listOf(100, 100), columns = 2, gap = 0))
        assertContentEquals(intArrayOf(0, 1, 2), keptColumns(before, listOf(100, 100, 100), columns = 3, gap = 0))
    }
}
