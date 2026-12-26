package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.withOwnExport
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudExportPayloadTest {

    private fun collections(rows: Int) = HashMap<String, Any>().apply {
        CoreCipher.PAYLOAD_COLLECTIONS.forEach { this[it] = ArrayList<Any>() }
        this["transactions"] = ArrayList((0 until rows).map { hashMapOf<String, Any>("description" to "row $it ".repeat(20)) })
    }

    @Test
    fun `the export rides next to the collections`() {
        val payload = withOwnExport(collections(3), "export")
        assertEquals("export", payload[CloudPayloadCodec.OWN_EXPORT])
        assertEquals(3, (payload["transactions"] as List<*>).size)
    }

    @Test
    fun `a document too large for both keeps only the export`() {
        val payload = withOwnExport(collections(10_000), "export")
        assertEquals("export", payload[CloudPayloadCodec.OWN_EXPORT])
        assertTrue((payload["transactions"] as List<*>).isEmpty())
    }

    @Test
    fun `no export leaves the collections as they are`() {
        assertEquals(null, withOwnExport(collections(1), null)[CloudPayloadCodec.OWN_EXPORT])
    }

    private val key = SecretKeySpec(ByteArray(32) { 7 }, "AES")

    private fun documentOf(export: String) =
        CoreCipher.buildEncryptedDocFields(withOwnExport(collections(3), export), key, CoreCipher.KEY_MODEL_KEYSTORE)

    private fun read(doc: Map<String, Any?>) = CoreCipher.resolveDocPayload(doc) { _, _, _ -> key }

    private fun exportOf(doc: Map<String, Any?>) =
        (read(doc) as CoreCipher.DocPayloadResult.Ready).payload[CloudPayloadCodec.OWN_EXPORT]

    @Test
    fun `a backup that fits stays readable for older versions`() {
        val doc = documentOf("export")
        assertEquals(CoreCipher.CIPHER_VERSION, doc[CoreCipher.FIELD_CIPHER_VERSION])
        assertEquals("export", exportOf(doc))
    }

    @Test
    fun `a large export is compressed and comes back equal`() {
        val export = (0 until 20_000).joinToString("\n") { "2026-01-01 10:00:00;Buy BTC;$it;EUR;${it * 0.37};crypto_purchase" }
        assertTrue(export.length > 1_200_000)
        val doc = documentOf(export)
        assertEquals(CoreCipher.CIPHER_VERSION_GZIP, doc[CoreCipher.FIELD_CIPHER_VERSION])
        assertTrue((doc[CoreCipher.FIELD_PAYLOAD] as ByteArray).size < 1_000_000)
        assertEquals(export, exportOf(doc))
    }

    @Test
    fun `an export that does not fit compressed either is refused`() {
        val random = Random(1)
        val export = String(CharArray(3_000_000) { ('!' + random.nextInt(90)) })
        assertThrows(CloudPayloadCodec.PayloadTooLargeException::class.java) { documentOf(export) }
    }

    /** The version field is outside the encryption: a wrong one must not end the app. */
    @Test
    fun `a payload that is not compressed as it says is malformed`() {
        val doc = documentOf("export").apply { this[CoreCipher.FIELD_CIPHER_VERSION] = CoreCipher.CIPHER_VERSION_GZIP }
        assertEquals(CoreCipher.UnreadableReason.PAYLOAD_MALFORMED, (read(doc) as? CoreCipher.DocPayloadResult.Unreadable)?.reason)
    }

    /** 200 MB of zeros are 200 KB compressed: unpacked without a cap they end the app. */
    @Test
    fun `a document that unpacks without end is malformed`() {
        val packed = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { gz -> repeat(200) { gz.write(ByteArray(1_000_000)) } }
        }.toByteArray()
        val doc = documentOf("export").apply {
            this[CoreCipher.FIELD_CIPHER_VERSION] = CoreCipher.CIPHER_VERSION_GZIP
            this[CoreCipher.FIELD_PAYLOAD] = CoreCipher.encrypt(key, packed)
        }
        assertEquals(CoreCipher.UnreadableReason.PAYLOAD_MALFORMED, (read(doc) as? CoreCipher.DocPayloadResult.Unreadable)?.reason)
    }
}
