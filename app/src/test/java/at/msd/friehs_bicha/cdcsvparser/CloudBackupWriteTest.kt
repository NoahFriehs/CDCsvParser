package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.core.writeCloudExport
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.DeviceKeys
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudBackupWriteTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** A device that never made its key. */
    private class FreshDevice : DeviceKeys {
        var key: SecretKey? = null
        override fun existingKeystoreKey() = key
        override fun getOrCreateKeystoreKey() = key ?: SecretKeySpec(ByteArray(32) { 7 }, "AES").also { key = it }
    }

    @Test
    fun `the first backup of a fresh install makes the device key`() {
        val device = FreshDevice()
        val doc = FirebaseUtil.buildEncryptedUserDoc(
            hashMapOf("dbVersion" to "1"),
            CoreCipher.PAYLOAD_COLLECTIONS.associateWith { ArrayList<Any>() },
            CloudKey(CoreCipher.KEY_MODEL_KEYSTORE, ""),
            device,
        )
        val read = CoreCipher.resolveDocPayload(doc) { model, salt, iterations ->
            FirebaseUtil.keyForDocMetadata(model, salt, iterations, "", device::existingKeystoreKey)
        }
        assertTrue(read is CoreCipher.DocPayloadResult.Ready)
    }

    @Test
    fun `reading a backup never makes a device key`() {
        val device = FreshDevice()
        assertNull(FirebaseUtil.keyForDocMetadata(CoreCipher.KEY_MODEL_KEYSTORE, null, null, "", device::existingKeystoreKey))
        assertNull(device.key)
    }

    /** Swiped away, then the backup is loaded again before the undo time ends. */
    @Test
    fun `a restored file is not deleted by an earlier swipe`() {
        val file = folder.root.resolve("cloud-backup.csv").toKotlinxPath()
        ImportDispatch.pendingDeletes.add("cloud-backup.csv")
        writeCloudExport(file, "restored")
        assertFalse(ImportDispatch.pendingDeletes.due("cloud-backup.csv"))
        assertEquals("restored", folder.root.resolve("cloud-backup.csv").readText())
    }
}
