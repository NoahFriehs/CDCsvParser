package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * A failure inside a core job (a cloud load, an import, a stock pass) is
 * reported and the scope keeps working - it never reaches the thread's
 * uncaught-exception handler, which ends the app.
 */
class CoreScopeTest {

    private val uncaught = AtomicReference<Throwable?>(null)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "core-scope-test").apply {
            setUncaughtExceptionHandler { _, e -> uncaught.set(e) }
        }
    }

    @After
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun aThrowingJobIsReportedAndTheScopeLivesOn() {
        val reported = AtomicReference<Throwable?>(null)
        val reportedLatch = CountDownLatch(1)
        val scope = coreScope(executor.asCoroutineDispatcher()) {
            reported.set(it)
            reportedLatch.countDown()
        }
        scope.launch { throw IllegalArgumentException("malformed cloud document") }
        assertTrue("the failure must be reported", reportedLatch.await(5, TimeUnit.SECONDS))
        assertEquals("malformed cloud document", reported.get()?.message)

        val next = CountDownLatch(1)
        scope.launch { next.countDown() }
        assertTrue("a later job still runs", next.await(5, TimeUnit.SECONDS))
        assertNull("nothing may reach the uncaught handler", uncaught.get())
    }
}
