package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.test.Test
import kotlin.test.assertEquals

class MapsTest {

    @Test
    fun iteratesInAscendingKeyOrder() {
        val sorted = mapOf(2024 to "b", 2021 to "a", 2026 to "c").sortedByKey()
        assertEquals(listOf(2021, 2024, 2026), sorted.keys.toList())
        assertEquals(listOf("a", "b", "c"), sorted.values.toList())
    }

    @Test
    fun keepsEveryEntryAndLeavesTheSourceAlone() {
        val source = mutableMapOf("z" to 1, "a" to 2)
        val sorted = source.sortedByKey()
        source["m"] = 3
        assertEquals(mapOf("a" to 2, "z" to 1), sorted)
    }
}
