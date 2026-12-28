package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A full copy made on one platform opens on every other one: the file below was written by the JDK's cryptography. */
@OptIn(ExperimentalEncodingApi::class)
class CopyAcrossPlatformsTest {
    private val cipher = assertNotNull(passwordCipher)
    private val text = "Käufe ".repeat(40)

    private fun open(bytes: ByteArray, password: String) =
        FullCopyFile.open(assertIs<FullCopyFile.Look.Ok>(FullCopyFile.look(bytes)).header, password, cipher)

    @Test
    fun aCopyFromAndroidOpensHere() {
        val copy = assertNotNull(open(Base64.decode(FROM_ANDROID), "Straße 12 €"))
        assertEquals(3, copy.modes)
        assertEquals(listOf("save/state", "leer.csv"), copy.files.map { it.name })
        assertEquals(text, copy.files[0].bytes.decodeToString())
        assertEquals(0, copy.files[1].bytes.size)
        assertNull(open(Base64.decode(FROM_ANDROID), "Strasse 12 €"))
    }

    @Test
    fun aCopyMadeHereOpensHere() {
        val made = FullCopyFile.write(assertNotNull(open(Base64.decode(FROM_ANDROID), "Straße 12 €")), "ä", 7L, cipher, iterations = 1000)
        assertEquals(text, assertNotNull(open(made, "ä")).files[0].bytes.decodeToString())
        assertNull(open(made, "a"))
    }

    @Test
    fun gzipComesBackAndKnowsItsLimits() {
        // Larger than one step of the platform's zlib, and hardly to compress.
        val bytes = ByteArray(300_000) { (it * 7919 shr 3).toByte() }
        val packed = cipher.compress(bytes)
        assertContentEquals(bytes, cipher.decompress(packed, bytes.size))
        assertNull(cipher.decompress(packed, bytes.size - 1))
        assertNull(cipher.decompress(packed.copyOf(packed.size / 2), bytes.size))
        assertNull(cipher.decompress("no gzip at all".encodeToByteArray(), 1000))
        assertNull(cipher.decompress(ByteArray(0), 1000))
        assertContentEquals(ByteArray(0), cipher.decompress(cipher.compress(ByteArray(0)), 0))
    }

    private companion object {
        const val FROM_ANDROID =
            "Q0RDU1ZDT1BZAAAAYXsiZm9ybWF0IjoxLCJzYXZlIjo5LCJjcmVhdGVkIjoxNzk4NDAwMDAwMDAwLCJzYWx0IjoieXZHVnRIMlNwQjB5U29LWm9YcEpqQT09" +
            "IiwiaXRlcmF0aW9ucyI6MTAwMH3GcsSuPeUCt83mQz7760QsBdq87hx2Q0ZEGloTyQosx4LakWoNs17uXIVjyRGeRirn+tiyANlHkgjmxcxEMlciovZGsyq1" +
            "KBWhGkdVMu1opDX22FBR47uNfh0d9L+bhtNOQu4YL9CVwwlk2osa96Rwa2hgu9hqxcjyiEuDz2WaQeQj4Q=="
    }
}
