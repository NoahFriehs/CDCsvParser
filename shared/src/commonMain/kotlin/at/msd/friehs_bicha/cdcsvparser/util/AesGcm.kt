package at.msd.friehs_bicha.cdcsvparser.util

/**
 * AES-GCM (NIST SP 800-38D, 96-bit IV, 128-bit tag) over a platform's plain
 * AES: for a platform whose own GCM Kotlin cannot reach. [encryptBlocks]
 * encrypts whole 16-byte blocks, each on its own (ECB), under the key. The
 * output is the one every other implementation gives (tested against the JDK's).
 */
internal class AesGcm(private val encryptBlocks: (ByteArray) -> ByteArray) {

    /** Ciphertext and tag. An [iv] must never come twice under one key. */
    fun seal(plain: ByteArray, iv: ByteArray, header: ByteArray): ByteArray {
        val cipher = crypt(plain, iv)
        return cipher + tag(cipher, iv, header)
    }

    /** null = another key, or something was changed. */
    fun open(sealed: ByteArray, iv: ByteArray, header: ByteArray): ByteArray? {
        if (sealed.size < BLOCK) return null
        val cipher = sealed.copyOf(sealed.size - BLOCK)
        val expected = tag(cipher, iv, header)
        var difference = 0
        // Every byte is looked at: the time says nothing about where they differ.
        for (i in 0 until BLOCK) difference = difference or (expected[i].toInt() xor sealed[cipher.size + i].toInt())
        return if (difference == 0) crypt(cipher, iv) else null
    }

    /** Counter mode from block 2 on (block 1 masks the tag); the same both ways. */
    private fun crypt(bytes: ByteArray, iv: ByteArray): ByteArray {
        val out = bytes.copyOf()
        var at = 0
        var counter = 2
        while (at < bytes.size) {
            val blocks = minOf(BATCH, (bytes.size - at + BLOCK - 1) / BLOCK)
            val counters = ByteArray(blocks * BLOCK)
            repeat(blocks) { putCounter(counters, it * BLOCK, iv, counter++) }
            val stream = encryptBlocks(counters)
            val end = minOf(bytes.size, at + stream.size)
            for (i in at until end) out[i] = (out[i].toInt() xor stream[i - at].toInt()).toByte()
            at = end
        }
        return out
    }

    private fun putCounter(into: ByteArray, at: Int, iv: ByteArray, counter: Int) {
        require(iv.size == IV) { "a 96-bit IV" }
        iv.copyInto(into, at)
        for (i in 0 until 4) into[at + IV + i] = (counter ushr (24 - 8 * i)).toByte()
    }

    private fun tag(cipher: ByteArray, iv: ByteArray, header: ByteArray): ByteArray {
        val h = encryptBlocks(ByteArray(BLOCK))
        val hash = Hash(long(h, 0), long(h, 8))
        hash.add(header)
        hash.add(cipher)
        hash.block(header.size * 8L, cipher.size * 8L)
        val mask = encryptBlocks(ByteArray(BLOCK).also { putCounter(it, 0, iv, 1) })
        return ByteArray(BLOCK) { i ->
            val word = if (i < 8) hash.high else hash.low
            ((word ushr (56 - 8 * (i % 8))).toInt() xor mask[i].toInt()).toByte()
        }
    }

    /** GHASH: the running product in GF(2^128) with the key [hHigh], [hLow]. */
    private class Hash(private val hHigh: Long, private val hLow: Long) {
        var high = 0L
            private set
        var low = 0L
            private set

        fun add(bytes: ByteArray) {
            var at = 0
            while (at < bytes.size) {
                // A last block that is not full is filled with zeros.
                val block = if (at + BLOCK <= bytes.size) bytes else bytes.copyOfRange(at, bytes.size).copyOf(BLOCK).also { at = 0 }
                block(long(block, at), long(block, at + 8))
                if (block !== bytes) return
                at += BLOCK
            }
        }

        fun block(a: Long, b: Long) {
            val x = high xor a
            val y = low xor b
            var zHigh = 0L
            var zLow = 0L
            var vHigh = hHigh
            var vLow = hLow
            for (i in 0 until 128) {
                val bit = if (i < 64) x ushr (63 - i) else y ushr (127 - i)
                // Without a branch on the data.
                val take = -(bit and 1L)
                zHigh = zHigh xor (vHigh and take)
                zLow = zLow xor (vLow and take)
                val carry = -(vLow and 1L)
                vLow = (vLow ushr 1) or (vHigh shl 63)
                vHigh = (vHigh ushr 1) xor (REDUCTION and carry)
            }
            high = zHigh
            low = zLow
        }
    }

    private companion object {
        const val BLOCK = 16
        const val IV = 12

        /** Blocks per call of the platform's AES. */
        const val BATCH = 4096
        const val REDUCTION = -0x1f00000000000000L   // 0xE1 in the top byte

        fun long(bytes: ByteArray, at: Int): Long {
            var out = 0L
            for (i in 0 until 8) out = (out shl 8) or (bytes[at + i].toLong() and 0xff)
            return out
        }
    }
}
