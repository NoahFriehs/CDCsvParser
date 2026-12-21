package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test(expected = CancellationException::class)
    fun aCancellationIsRethrown() {
        runBlocking { stepCatching { throw CancellationException("stopped") } }
    }
}
