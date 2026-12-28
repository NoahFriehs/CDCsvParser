package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.util.KeyFileCipher
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

/** Two stores share one key file and each makes its own cipher per call. */
class KeyFileCipherTest {
    @Test
    fun twoFirstSecretsAtOnceBothOpenAgain() {
        var lost = 0
        repeat(100) {
            val dir = Files.createTempDirectory("key").toFile()
            val key = File(dir, "secrets.key")
            val gate = CyclicBarrier(2)
            val out = arrayOfNulls<ByteArray>(2)
            val stores = (0..1).map { i ->
                thread {
                    gate.await()
                    out[i] = runCatching { KeyFileCipher(key).seal(byteArrayOf(i.toByte())) }.getOrNull()
                }
            }
            stores.forEach { it.join() }
            if (out.any { o -> o == null || runCatching { KeyFileCipher(key).open(o) }.isFailure }) lost++
            dir.deleteRecursively()
        }
        assertEquals(0, lost, "of 100")
    }
}
