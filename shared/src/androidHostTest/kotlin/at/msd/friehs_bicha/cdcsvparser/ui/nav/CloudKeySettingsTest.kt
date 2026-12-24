package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.core.CloudAccount
import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.core.cloudAccount
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.SecretCipher
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The cloud key on the Account page: the stored key is always the one the cloud document is under. */
class CloudKeySettingsTest {

    private lateinit var dir: Path
    private val account = FakeAccount()
    private var diskFull = false

    @Before
    fun setUp() {
        dir = Path(kotlin.io.path.createTempDirectory("cloudkey").toString())
        SecretStore.fileProvider = { Path(dir, SecretStore.FILE) }
        SecretStore.cipherProvider = {
            object : SecretCipher {
                override fun seal(plain: ByteArray) = if (diskFull) throw IllegalStateException("disk full") else plain
                override fun open(sealed: ByteArray) = sealed
            }
        }
        SecretStore.dropCache()
        PreferenceStore.resetForTest()
        PreferenceStore.applyLoaded(emptyMap())
        cloudAccount = account
    }

    @After
    fun tearDown() {
        cloudAccount = null
        SecretStore.dropCache()
        PreferenceStore.resetForTest()
        dir.deleteRecursively()
    }

    /** Runs [change] and waits until the page is done with the cloud. */
    private fun SettingsViewModel.settled(change: SettingsViewModel.() -> Unit) {
        change()
        Thread.sleep(300)
    }

    @Test
    fun `choosing the password option alone changes no stored key`() {
        val vm = SettingsViewModel()
        vm.settled { changeCloudKeyModel(1) }
        assertEquals(1, vm.cloudKeyModelIndex)
        assertEquals("every save would fail without a password", ServicePrefs.KEY_MODEL_KEYSTORE, ServicePrefs.cloudKeyModel)
    }

    @Test
    fun `apply stores the password and the option together`() {
        val vm = SettingsViewModel()
        vm.settled { changeCloudKeyModel(1) }
        vm.changeCloudPassword("hunter2")
        assertTrue(vm.cloudPasswordApplyEnabled)
        vm.settled { applyCloudPassword() }
        assertEquals(ServicePrefs.KEY_MODEL_PASSWORD, ServicePrefs.cloudKeyModel)
        assertEquals("hunter2", ServicePrefs.cloudPassword)
        assertFalse(vm.cloudPasswordApplyEnabled)
    }

    @Test
    fun `a failed switch back to the device key keeps the password option`() {
        ServicePrefs.cloudKeyModel = ServicePrefs.KEY_MODEL_PASSWORD
        ServicePrefs.cloudPassword = "hunter2"
        account.lands = false
        val vm = SettingsViewModel()
        vm.settled { changeCloudKeyModel(0) }
        assertEquals(ServicePrefs.KEY_MODEL_PASSWORD, ServicePrefs.cloudKeyModel)
        assertEquals(1, vm.cloudKeyModelIndex)
    }

    @Test
    fun `a password this device could not store stays open for another Apply`() {
        ServicePrefs.cloudKeyModel = ServicePrefs.KEY_MODEL_PASSWORD
        ServicePrefs.cloudPassword = "old"
        val vm = SettingsViewModel()
        vm.changeCloudPassword("new")
        diskFull = true
        vm.settled { applyCloudPassword() }
        assertEquals("old", ServicePrefs.cloudPassword)
        assertTrue("Apply must not look done", vm.cloudPasswordApplyEnabled)
    }

    @Test
    fun `an API key this device could not store is said to be unsaved until a write lands`() {
        val vm = SettingsViewModel(keyPauseMs = 0)
        vm.changeCgKey("cg-old")
        vm.changeCcKey("cc-old")
        assertTrue(vm.cgKeyStored && vm.ccKeyStored)
        diskFull = true
        vm.changeCgKey("cg-new")
        assertFalse(vm.cgKeyStored)
        assertTrue("the other key is untouched", vm.ccKeyStored)
        vm.changeCcKey("")
        assertFalse("a key that could not be deleted is still in use", vm.ccKeyStored)
        assertEquals("cg-old", ServicePrefs.coinGeckoApiKey)
        assertEquals("cc-old", ServicePrefs.cryptoCompareApiKey)
        diskFull = false
        vm.changeCgKey("cg-new2")
        assertTrue(vm.cgKeyStored)
        assertEquals("cg-new2", ServicePrefs.coinGeckoApiKey)
    }

    @Test
    fun `reading the stored keys again clears the unsaved mark`() {
        val vm = SettingsViewModel(keyPauseMs = 0)
        diskFull = true
        vm.changeCgKey("cg-new")
        assertFalse(vm.cgKeyStored)
        vm.readPreferences()
        assertTrue(vm.cgKeyStored)
        assertEquals("", vm.cgKey)
    }

    private class FakeAccount : CloudAccount {
        var lands = true
        override val signedIn = true
        override fun signIn(email: String, password: String, onResult: (CloudAccount.SignIn) -> Unit) = Unit
        override fun signUp(email: String, password: String, onResult: (ok: Boolean, error: String?) -> Unit) = Unit
        override fun sendPasswordReset(email: String, onResult: (ok: Boolean) -> Unit) = Unit
        override fun signOut() = Unit
        override suspend fun delete() = CloudAccount.Deletion.FAILED
        override suspend fun reEncrypt(oldPassword: String, key: CloudKey) = lands
    }
}
