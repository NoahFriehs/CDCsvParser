package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.withOwnExport
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import org.junit.Assert.assertEquals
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
}
