package at.msd.friehs_bicha.cdcsvparser.core

import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppSettings
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_too_large
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_save_waiting
import at.msd.friehs_bicha.cdcsvparser.shared.resources.data_saved_successfully
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_saving_data
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.Toasts
import at.msd.friehs_bicha.cdcsvparser.util.buildCollectionsMap
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext


private const val TAG = "CoreService"

/**
 * Saves the data to Firebase as the canonical ENCRYPTED document:
 * `appSettings` (incl. `dbVersion`) in the clear so the version
 * gate can run before any decrypt attempt, plus the
 * wallet/transaction collections as one AES-256-GCM blob with
 * the cipher metadata (version / key model / KDF salt). The
 * mapping + the encryption (incl. the password-model KDF) run on
 * the IO pool - never on the core thread. Without [replace] a document
 * this device neither loaded nor wrote stays as it is. [epoch] = the
 * [WipeEpoch] of all data when the save was asked for: the model of a save
 * that waited through a wipe is empty and must not replace the backup.
 */
internal suspend fun CoreService.Companion.saveToFireBase(replace: Boolean, epoch: Long): CloudSaveResult =
    CloudBackup.exclusiveUnlessWiped(epoch) { writeModelToFireBase(replace, epoch) } ?: CloudSaveResult.WIPED

private suspend fun CoreService.Companion.writeModelToFireBase(replace: Boolean, epoch: Long): CloudSaveResult {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    if (uid == null) {
        FileLog.e(TAG, "saveToFireBase: user is null")
        Toasts.show(App.instance, Res.string.error_saving_data)
        return CloudSaveResult.FAILED
    }
    val appSettings = AppSettings(
        uid,
        AppTypePrefs.selectedType,
        AppTypePrefs.useStrictType
    )
    appSettings.revision = randomId()
    if (hasCardTx) appSettings.hasCardTx = "true"
    if (hasCryptoTx) appSettings.hasCryptoTx = "true"

    try {
        val ownExport = csvExport()
        val docFields = withContext(Dispatchers.IO) {
            val collections = buildCollectionsMap(
                walletsFeed.value.orEmpty(),
                outsideWalletsFeed.value.orEmpty(),
                transactionsFeed.value.orEmpty(),
                cardWalletsFeed.value.orEmpty(),
                cardTransactionsFeed.value.orEmpty(),
            )
            FirebaseUtil.buildEncryptedUserDoc(appSettings.toHashMap(), withOwnExport(collections, ownExport))
        }
        val known = ServicePrefs.cloudRevisions(uid)
        ServicePrefs.addCloudRevision(uid, appSettings.revision)
        val result = FirebaseUtil.replaceUserDoc(uid, Firebase.firestore, docFields) { revision ->
            replace || CloudBackup.mayReplace(revision, known)
        }
        // The wipe forgot the revisions: storing this one would let the empty model replace the backup.
        if (WipeEpoch.currentData() != epoch) return CloudSaveResult.WIPED
        when (result) {
            CloudSaveResult.WRITTEN -> {
                ServicePrefs.setCloudRevision(uid, appSettings.revision)
                StartupPrefs.markCloudMigrationDone(uid)
                Toasts.show(App.instance, Res.string.data_saved_successfully)
            }
            CloudSaveResult.OFFLINE -> Toasts.show(App.instance, Res.string.cloud_save_waiting)
            CloudSaveResult.FAILED -> Toasts.show(App.instance, Res.string.error_saving_data)
            CloudSaveResult.NOT_LOADED_HERE, CloudSaveResult.TOO_LARGE, CloudSaveResult.WIPED -> Unit
        }
        return result
    } catch (e: CancellationException) {
        throw e
    } catch (e: CloudPayloadCodec.PayloadTooLargeException) {
        FileLog.e(TAG, "saveToFireBase: too large for one document: ${e.message}")
        Toasts.show(App.instance, Res.string.cloud_backup_too_large, Toast.LENGTH_LONG)
        return CloudSaveResult.TOO_LARGE
    } catch (e: Exception) {
        FileLog.e(TAG, "saveToFireBase: failed to build the encrypted document: ${e.message}")
        Toasts.show(App.instance, Res.string.error_saving_data)
        return CloudSaveResult.FAILED
    }
}

/**
 * [collections] + the app's own export: a restore rebuilds the full model
 * from the export. When both would not fit one document the collections
 * (only older versions read them) are left empty.
 */
internal fun withOwnExport(collections: HashMap<String, Any>, ownExport: String?): HashMap<String, Any> {
    if (ownExport.isNullOrEmpty()) return collections
    val full = HashMap(collections).apply { this[CloudPayloadCodec.OWN_EXPORT] = ownExport }
    if (CloudPayloadCodec.encodePayload(full).size <= CloudPayloadCodec.LIMIT_BYTES) return full
    FileLog.w(TAG, "Cloud save: the document carries the export only (the collections would not fit)")
    return HashMap<String, Any>().apply {
        CoreCipher.PAYLOAD_COLLECTIONS.forEach { this[it] = java.util.ArrayList<Any>() }
        this[CloudPayloadCodec.OWN_EXPORT] = ownExport
    }
}
