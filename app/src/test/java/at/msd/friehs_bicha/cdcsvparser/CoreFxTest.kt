package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreFx
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CoreFxTest {

    @Test
    fun rateLinesAreDatedAndSortedPerCurrency() {
        val march4 = LocalDate.of(2024, 3, 4).toEpochDay()
        val march1 = LocalDate.of(2024, 3, 1).toEpochDay()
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
}
