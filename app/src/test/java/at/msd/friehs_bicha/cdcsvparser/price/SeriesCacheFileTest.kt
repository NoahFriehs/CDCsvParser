package at.msd.friehs_bicha.cdcsvparser.price

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.concurrent.thread
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

class SeriesCacheFileTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `a write reads back and leaves no temp file`() {
        val file = tmp.newFile("cache.json").toKotlinxPath()
        val entries = mapOf("BTC" to SeriesCacheFile.Entry(20_000, listOf(10L to 1.5, 20L to 2.5)))
        SeriesCacheFile.write(file, "d", entries)
        assertEquals(entries, SeriesCacheFile.read(file, "d"))
        assertEquals(listOf("cache.json"), tmp.root.list()!!.toList())
    }

    @Test
    fun `concurrent writers leave one whole file`() {
        val file = tmp.newFile("cache.json").toKotlinxPath()
        val writers = (1..8).map { n ->
            val entries = mapOf("S$n" to SeriesCacheFile.Entry(n.toLong(), List(2_000) { it.toLong() to n.toDouble() }))
            thread { repeat(5) { SeriesCacheFile.write(file, "a", entries) } }
        }
        writers.forEach { it.join() }
        val read = SeriesCacheFile.read(file, "a")
        assertEquals(1, read.size)
        assertEquals(2_000, read.values.single().points.size)
        assertEquals(listOf("cache.json"), tmp.root.list()!!.toList())
    }
}
