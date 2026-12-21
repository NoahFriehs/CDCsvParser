package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusy
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeoutException

class CoreBusyTest {

    @Test
    fun `a busy core yields null and asks for the snackbar`() = runBlocking {
        val event = async(start = CoroutineStart.UNDISPATCHED) { CoreBusy.events.first() }
        val value: List<String>? = orBusy { throw CoreBusyException(TimeoutException()) }
        assertNull(value)
        event.await()
    }

    @Test
    fun `an answering core passes its value through`() = runBlocking {
        assertEquals(listOf("a"), coreOrBusy { listOf("a") })
    }

    @Test(expected = IllegalStateException::class)
    fun `other failures are not swallowed`() {
        orBusy { throw IllegalStateException("boom") }
    }
}
