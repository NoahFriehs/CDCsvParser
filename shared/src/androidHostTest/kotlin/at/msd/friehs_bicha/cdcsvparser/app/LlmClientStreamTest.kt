package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A streamed round over a real socket: events read line by line, a redirect refused. */
class LlmClientStreamTest {

    private lateinit var server: ServerSocket
    private val requests = CopyOnWriteArrayList<String>()

    /** Serves every request with [reply] (status line + headers + body). */
    private fun serve(reply: String) {
        server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val input = it.getInputStream().bufferedReader()
                    val head = generateSequence { input.readLine()?.takeIf { line -> line.isNotEmpty() } }.toList()
                    val length = head.firstOrNull { line -> line.startsWith("content-length:", ignoreCase = true) }
                        ?.substringAfter(':')?.trim()?.toInt() ?: 0
                    val body = CharArray(length).also { buf -> var read = 0; while (read < length) read += input.read(buf, read, length - read) }
                    requests.add(head.joinToString("\n") + "\n\n" + String(body))
                    it.getOutputStream().write(reply.toByteArray())
                }
            }
        }
    }

    @After
    fun tearDown() = server.close()

    private fun endpoint() = LlmSummary.Endpoint(Provider.LOCAL, "http://127.0.0.1:${server.localPort}/v1", "m", "")

    private fun content(text: String) = "data: {\"choices\":[{\"index\":0,\"delta\":{\"content\":\"$text\"}}]}\n\n"

    @Test
    fun eventsAreShownAsTheyArriveAndEndInTheAnswer() {
        val events = content("Hel") + content("lo") + "data: [DONE]\n\n"
        serve("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${events.length}\r\nConnection: close\r\n\r\n$events")
        val shown = ArrayList<String>()

        val turn = LlmClient.streamTurn(endpoint(), "sys", listOf(Message.User("q")), emptyList(), false, LlmClient.Handle()) {
            shown.add(it.answer)
        }

        assertEquals(Turn.Answer("Hello"), turn)
        assertEquals(listOf("Hel", "Hello"), shown)
        val request = requests.single()
        assertTrue(request, request.contains("content-type: application/json; charset=UTF-8", ignoreCase = true))
        assertTrue(request, request.contains("\"stream\":true"))
    }

    @Test
    fun theContextSizeIsAskedOnceAndTheUsersNumberGoesBefore() {
        val body = """{"default_generation_settings":{"n_ctx":8192}}"""
        serve("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body")
        assertEquals(16_384, LlmClient.contextWindow(endpoint().copy(contextTokens = 16_384)))
        assertEquals(null, LlmClient.contextWindow(endpoint().copy(provider = Provider.ANTHROPIC, contextTokens = 16_384)))
        assertEquals(0, requests.size)
        assertEquals(8192, LlmClient.contextWindow(endpoint()))
        assertEquals(8192, LlmClient.contextWindow(endpoint()))
        assertTrue(requests.single(), requests.single().startsWith("GET /props?model=m "))
    }

    @Test
    fun aServerWithoutASizeIsNoFailure() {
        serve("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        assertEquals(null, LlmClient.contextWindow(endpoint()))
        server.close()
        assertEquals(null, LlmClient.contextWindow(endpoint()))
    }

    @Test
    fun aServerWithoutASizeIsNotAskedAtEveryQuestion() {
        serve("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        repeat(3) { assertEquals(null, LlmClient.contextWindow(endpoint())) }
        assertEquals(1, requests.size)
        // The connection test wants to know how it is now.
        assertEquals(null, LlmClient.contextWindow(endpoint(), again = true))
        assertEquals(2, requests.size)
    }

    @Test
    fun aRedirectIsAFailureNotFollowed() {
        serve("HTTP/1.1 302 Found\r\nLocation: http://example.invalid/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")

        val turn = LlmClient.sendTurn(endpoint(), "sys", listOf(Message.User("q")), emptyList())

        assertTrue(turn.toString(), turn is Turn.Failed)
        assertEquals(1, requests.size)
    }
}
