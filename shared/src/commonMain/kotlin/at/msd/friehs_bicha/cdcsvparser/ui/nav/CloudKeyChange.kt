package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.core.CloudBackup
import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.core.cloudAccount
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_not_stored
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

/**
 * The change of the cloud document's key. One for the process: it outlives
 * the Account page, and a second visit must neither start another one beside
 * it nor take the old password for the document's.
 */
internal object CloudKeyChange {

    private const val TAG = "CloudKeyChange"

    /** The key the cloud document is under, as stored on this device. */
    var committed by mutableStateOf(CloudKey(ServicePrefs.KEY_MODEL_KEYSTORE, ""))
        private set

    /** A change is being written to the cloud (Apply waits for it). */
    var applying by mutableStateOf(false)
        private set

    /** What a change has to say; shown once. */
    var note by mutableStateOf<StringResource?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var job: Job? = null

    fun readStored() {
        committed = CloudKey(ServicePrefs.cloudKeyModel, ServicePrefs.cloudPassword)
    }

    fun noteShown() {
        note = null
    }

    /** Calls [then] after the change that runs now, if one does. */
    fun whenDone(then: () -> Unit) {
        if (applying) job?.invokeOnCompletion { then() }
    }

    /**
     * Re-encrypts under [key] (the stored password is the read key) and
     * stores it only once the cloud holds no document under the old one; a
     * failed run keeps the old key and the way to try again.
     */
    fun start(key: CloudKey, onEnd: (landed: Boolean) -> Unit) {
        if (applying) return
        applying = true
        val epoch = WipeEpoch.currentData()
        job = scope.launch {
            var landed = false
            try {
                CloudBackup.exclusive {
                    when {
                        cloudAccount?.reEncrypt(ServicePrefs.cloudPassword, key) != true -> Unit
                        // The wipe emptied the secrets: the password must not come back.
                        WipeEpoch.currentData() != epoch -> FileLog.i(TAG, "All data was deleted; the new cloud key is not stored.")
                        ServicePrefs.storeCloudKey(key) -> landed = true
                        else -> note = Res.string.cloud_password_not_stored
                    }
                }
            } finally {
                readStored()
                onEnd(landed)
                applying = false
            }
        }
    }
}
