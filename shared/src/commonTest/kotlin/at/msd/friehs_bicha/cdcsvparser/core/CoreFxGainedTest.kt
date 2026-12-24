package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.test.Test
import kotlin.test.assertEquals

class CoreFxGainedTest {

    @Test
    fun ratesAnotherPassFetchedSinceTheParseCountAsNew() {
        assertEquals(listOf("USD"), CoreFx.gained(setOf("USD", "CHF"), mapOf("USD" to 250, "CHF" to 90), mapOf("CHF" to 90)))
    }

    @Test
    fun theRatesTheParseHadAreNotNew() {
        assertEquals(emptyList(), CoreFx.gained(setOf("USD"), mapOf("USD" to 250), mapOf("USD" to 250)))
        assertEquals(emptyList(), CoreFx.gained(setOf("USD"), emptyMap(), emptyMap()))
    }
}
