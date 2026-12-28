package at.msd.friehs_bicha.cdcsvparser.util

import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** [AesGcm] gives the JDK's bytes: a copy made on a phone opens on an iPhone, and back. */
class AesGcmTest {

    private fun ours(key: ByteArray) = AesGcm { blocks ->
        Cipher.getInstance("AES/ECB/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }.doFinal(blocks)
    }

    private fun jdk(mode: Int, key: ByteArray, iv: ByteArray, header: ByteArray, input: ByteArray): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(header)
            doFinal(input)
        }

    @Test
    fun theBytesAreTheJdksForEveryLength() {
        val random = Random(20261228)
        // Around the block borders, around a batch of blocks, and an ordinary file.
        val sizes = (0..66) + listOf(255, 256, 65_535, 65_536, 65_537, 131_071, 400_000)
        for (size in sizes) for (headerSize in listOf(0, 1, 16, 137)) {
            if (size > 1000 && headerSize != 137) continue
            val key = random.nextBytes(32)
            val iv = random.nextBytes(12)
            val header = random.nextBytes(headerSize)
            val plain = random.nextBytes(size)
            val sealed = ours(key).seal(plain, iv, header)
            assertArrayEquals("$size/$headerSize", jdk(Cipher.ENCRYPT_MODE, key, iv, header, plain), sealed)
            assertArrayEquals(plain, ours(key).open(sealed, iv, header))
            assertArrayEquals(plain, jdk(Cipher.DECRYPT_MODE, key, iv, header, sealed))
        }
    }

    @Test
    fun anyChangedBitOpensNothing() {
        val key = Random(1).nextBytes(32)
        val iv = Random(2).nextBytes(12)
        val header = Random(3).nextBytes(20)
        val sealed = ours(key).seal(Random(4).nextBytes(40), iv, header)
        fun flipped(bytes: ByteArray, bit: Int) = bytes.copyOf().also { it[bit / 8] = (it[bit / 8].toInt() xor (1 shl (bit % 8))).toByte() }
        for (bit in 0 until sealed.size * 8) assertNull("sealed $bit", ours(key).open(flipped(sealed, bit), iv, header))
        for (bit in 0 until header.size * 8) assertNull("header $bit", ours(key).open(sealed, iv, flipped(header, bit)))
        for (bit in 0 until iv.size * 8) assertNull("iv $bit", ours(key).open(sealed, flipped(iv, bit), header))
        assertNull(ours(flipped(key, 0)).open(sealed, iv, header))
        for (size in 0..15) assertNull(ours(key).open(sealed.copyOf(size), iv, header))
        assertEquals(40, ours(key).open(sealed, iv, header)!!.size)
    }
}
