package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The history-file reader closes its source however the read ends. */
class FileUtilTest {

    /** Serves [text], then fails the read once it is used up (a storage error mid-file) when [failAtEnd]. */
    private class TestSource(text: String, private val failAtEnd: Boolean) : RawSource {
        private val bytes = text.encodeToByteArray()
        private var pos = 0
        var closed = false

        override fun readAtMostTo(sink: Buffer, byteCount: Long): Long {
            if (pos < bytes.size) {
                sink.writeByte(bytes[pos++])
                return 1
            }
            if (failAtEnd) throw IOException("storage gone")
            return -1
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun aReadErrorStillClosesTheSource() {
        val source = TestSource("a,b\n1,2\n", failAtEnd = true)
        assertThrows(IOException::class.java) { readLines(source) }
        assertTrue("the source must be closed after a failed read", source.closed)
    }

    @Test
    fun aCompleteReadReturnsTheLinesAndCloses() {
        val source = TestSource("a,b\n1,2\n", failAtEnd = false)
        assertEquals(listOf("a,b", "1,2"), readLines(source))
        assertTrue(source.closed)
    }
}
