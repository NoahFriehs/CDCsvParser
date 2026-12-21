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
}
