package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreFx
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.LocalDate

class CoreFxTest {

    @Test
    fun rateLinesAreDatedAndSortedPerCurrency() {
        val march4 = LocalDate(2024, 3, 4).toEpochDays()
        val march1 = LocalDate(2024, 3, 1).toEpochDays()
        val lines = CoreFx.rateLines(
            mapOf(
                "USD" to mapOf(march4 to 0.9, march1 to 0.92),
                "GBP" to mapOf(march1 to 1.17),
            ),
        )
        assertEquals(
            listOf("USD;2024-03-01;0.92", "USD;2024-03-04;0.9", "GBP;2024-03-01;1.17"),
            lines,
        )
    }

    @Test
    fun noTablesNoLines() {
        assertEquals(emptyList<String>(), CoreFx.rateLines(emptyMap()))
    }

    @Test
    fun resumeParsesAgainOnlyForACachedNeededCurrency() {
        val usd = mapOf("USD" to mapOf(19_800L to 0.92))
        assertEquals(true, CoreFx.reparseOnResume(mapOf("USD" to 3), usd))
        assertEquals(false, CoreFx.reparseOnResume(mapOf("GBP" to 1), usd))
        assertEquals(false, CoreFx.reparseOnResume(mapOf("USD" to 3), mapOf("USD" to emptyMap())))
        assertEquals(false, CoreFx.reparseOnResume(emptyMap(), usd))
    }
}
