package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConcurrentTest {

    private class Busy : RuntimeException()

    private val worker = CoroutineScope(SupervisorJob() + serialDispatcher("concurrent-test"))

    @Test
    fun `awaitBlocking returns the block's value from the worker thread`() {
        val thread = awaitBlocking(worker, 5.seconds, ::Busy) { Thread.currentThread() }
        // Debug mode adds " @coroutine#N" to the name of a thread running a coroutine.
        assertTrue(thread.name.startsWith("concurrent-test"))
        assertTrue(thread !== Thread.currentThread())
    }

    @Test
    fun `awaitBlocking throws the block's own failure`() {
        val boom = IllegalStateException("boom")
        try {
            awaitBlocking(worker, 5.seconds, ::Busy) { throw boom }
            fail("no exception")
        } catch (e: IllegalStateException) {
            assertSame(boom, e)
        }
    }

    @Test
    fun `a busy worker times out, drops the queued block and lets the running one finish`() {
        val release = CompletableDeferred<Unit>()
        val running = CompletableDeferred<Unit>()
        val finished = atomic(false)
        worker.launch {
            running.complete(Unit)
            runBlocking { release.await() }
            finished.value = true
        }
        runBlocking { running.await() }

        val queuedRan = atomic(false)
        try {
            awaitBlocking(worker, 50.milliseconds, ::Busy) { queuedRan.value = true }
            fail("no timeout")
        } catch (_: Busy) {
        }
        release.complete(Unit)
        // A later block runs after the long one: the dropped block never did.
        awaitBlocking(worker, 5.seconds, ::Busy) { }
        assertTrue(finished.value)
        assertFalse(queuedRan.value)
    }

    @Test
    fun `getOrPut keeps the first stored value`() {
        val map = ConcurrentMap<String, Int>()
        assertEquals(1, map.getOrPut("a") { 1 })
        assertEquals(1, map.getOrPut("a") { 2 })
    }

    @Test
    fun `remove with a value only removes a matching entry`() {
        val map = ConcurrentMap<String, Long>()
        map["a"] = 1L
        assertFalse(map.remove("a", 2L))
        assertTrue(map.remove("a", 1L))
        assertFalse(map.containsKey("a"))
    }

    @Test
    fun `forEach walks a snapshot a writer cannot break`() {
        val map = ConcurrentMap<String, Int>()
        repeat(10) { map["k$it"] = it }
        var seen = 0
        map.forEach { (key, _) ->
            map.remove(key)
            map["new-$key"] = 0
            seen++
        }
        assertEquals(10, seen)
        assertEquals(10, map.keys.size)
    }

    @Test
    fun `concurrent writers lose no entry`() = runBlocking {
        val map = ConcurrentMap<Int, Int>()
        val pool = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        withTimeout(10.seconds) {
            (0 until 8).map { t -> pool.launch { repeat(500) { map[t * 1000 + it] = it } } }.forEach { it.join() }
        }
        assertEquals(4000, map.keys.size)
    }
}
