package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** A failed step is skipped; a cancelled one stops the caller (a stopped worker must not carry on). */
class StepCatchingTest {

    @Test
    fun aFailureIsCaught() = runBlocking {
        val r = stepCatching { error("boom") }
        assertTrue(r.isFailure)
    }

    @Test
    fun aValuePassesThrough() = runBlocking {
        assertEquals(3, stepCatching { 3 }.getOrNull())
    }

    @Test
    fun aCancellationIsRethrown() {
        assertFailsWith<CancellationException> {
            runBlocking { stepCatching { throw CancellationException("stopped") } }
        }
    }
}
