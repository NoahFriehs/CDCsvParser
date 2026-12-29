package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Stop must cut a blocking (non-streamed) round off at the socket, not
 * wait for the client's minutes-long timeouts.
 */
class LlmClientCancelTest {

    // Accepts connections and never answers: a model still thinking.
    private lateinit var server: ServerSocket
    private val accepted = CopyOnWriteArrayList<Socket>()
    private val connected = CountDownLatch(1)

    @Before
    fun setUp() {
        server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                accepted.add(socket)
                connected.countDown()
            }
        }
    }

    @After
    fun tearDown() {
        server.close()
        accepted.forEach { runCatching { it.close() } }
    }

    private fun endpoint() =
        LlmSummary.Endpoint(Provider.LOCAL, "http://127.0.0.1:${server.localPort}/v1", "m", "")

    private fun send(handle: LlmClient.Handle): Turn =
        LlmClient.sendTurn(endpoint(), "sys", listOf(Message.User("q")), emptyList(), handle = handle)

    @Test
    fun cancelEndsTheInFlightBlockingRound() {
        val handle = LlmClient.Handle()
        val result = AtomicReference<Turn>()
        val worker = thread { result.set(send(handle)) }
        assertTrue("the request reached the server", connected.await(5, TimeUnit.SECONDS))

        val started = System.nanoTime()
        handle.cancel()
        worker.join(5_000)

        assertEquals(Turn.Failed(LlmClient.STOPPED), result.get())
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 5_000)
    }

    @Test
    fun aStoppedHandleNeverConnects() {
        val handle = LlmClient.Handle().apply { cancel() }

        assertEquals(Turn.Failed(LlmClient.STOPPED), send(handle))
        assertEquals(0, accepted.size)
    }

    /** Asks for the context size and stops once the request number [nth] has arrived; the time it took in ms. */
    private fun askAndStop(nth: Int): Long {
        val handle = LlmClient.Handle()
        val stopper = thread {
            val limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(4)
            while (accepted.size < nth && System.nanoTime() < limit) Thread.sleep(5)
            handle.cancel()
        }
        val started = System.nanoTime()
        assertEquals(null, LlmClient.contextWindow(endpoint(), handle))
        stopper.join()
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
    }

    @Test
    fun stopEndsTheQuestionForTheContextSize() {
        val first = askAndStop(1)
        assertTrue("took $first ms", first < 2_000)
        // Stopped is no answer: the next question asks the server again.
        askAndStop(2)
        assertEquals(2, accepted.size)

        assertEquals(null, LlmClient.contextWindow(endpoint(), LlmClient.Handle().apply { cancel() }))
        assertEquals(2, accepted.size)
    }
}
