package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InputStream

/** The history-file reader closes its stream however the read ends. */
class FileUtilTest {

    /** Serves [text], then fails the read once it is used up (a storage error mid-file). */
    private class FailingStream(text: String) : InputStream() {
        private val bytes = text.toByteArray()
        private var pos = 0
        var closed = false

        override fun read(): Int {
            if (pos < bytes.size) return bytes[pos++].toInt() and 0xff
            throw IOException("storage gone")
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun aReadErrorStillClosesTheStream() {
        val stream = FailingStream("a,b\n1,2\n")
        assertThrows(IOException::class.java) { FileUtil.readInputStreamAsList(stream) }
        assertTrue("the stream must be closed after a failed read", stream.closed)
    }

    @Test
    fun aCompleteReadReturnsTheLinesAndCloses() {
        var closed = false
        val stream = object : InputStream() {
            private val inner = "a,b\n1,2\n".byteInputStream()
            override fun read(): Int = inner.read()
            override fun close() {
                closed = true
            }
        }
        assertEquals(listOf("a,b", "1,2"), FileUtil.readInputStreamAsList(stream))
        assertTrue(closed)
    }
}
