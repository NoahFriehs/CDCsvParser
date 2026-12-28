package at.msd.friehs_bicha.cdcsvparser.core

import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.app.AppSettings
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCardTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCryptoTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletNames
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_restore_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_restore_sheet_kept
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_loading_data
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.CloudMigration
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.Toasts
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.mapAt
import at.msd.friehs_bicha.cdcsvparser.util.mapListAt
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.transactionFromCloud
import at.msd.friehs_bicha.cdcsvparser.util.walletFromCloud
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletData
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletXmlSerializer
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.getString


private const val TAG = "CoreService"

/**
 * Saves the data to Firebase
 */
internal suspend fun CoreService.handleSaveDataToFirebase(replace: Boolean): CloudSaveResult {
    val epoch = WipeEpoch.currentData()
    if (FirebaseAuth.getInstance().currentUser == null) {
        FileLog.e(TAG, "User is null")
        return CloudSaveResult.FAILED
    }

    //wait until walletNames is set (bounded, so we can never spin forever);
    // a model of the user's entries alone posts none
    try {
        withTimeout(30_000) {
            while (walletNames.value == null && getModes() > 0) {
                FileLog.v(TAG, "Waiting for walletNames to be set.")
                delay(500)
            }
        }
    } catch (e: TimeoutCancellationException) {
        FileLog.e(TAG, "Timed out waiting for walletNames to be set.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return CloudSaveResult.FAILED
    }

    return CoreService.saveToFireBase(replace, epoch)
}

/**
 * Loads the data from Firebase
 */
internal suspend fun CoreService.handleLoadFromCloud(onArrived: () -> Unit): Boolean {
    // A failed load leaves the live model as it was: its file list and
    // combined selection still describe it.
    restoredFromExport = false
    if (!loadFromFirebase(onArrived)) return false
    CloudBackup.loaded()
    // A document with the app's export was imported as a model file (the
    // import set the file record and saved); one without restored rows only.
    if (restoredFromExport) return true
    replaceClearsCombinedState()
    ModelReplaced.follow(ModelReplaced.Reason.CLOUD)
    provideDataToActivity()
    // The restored model is the fast-start state from now on: without the
    // save the next cold start loads the model it replaced.
    checkAndSetModes()
    if (!save(savePath)) FileLog.w(TAG, "Saving the restored C++ state failed.")
    return true
}

/**
 * Loads the data from Firebase.
 * Runs the (JNI-touching) loadFromMap on the cpp-core thread by
 * suspending here instead of hopping to the Firestore callback thread.
 */
internal suspend fun CoreService.loadFromFirebase(onArrived: () -> Unit): Boolean {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    if (uid == null) {
        FileLog.e(TAG, "loadFromFirebase: user is null")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    val db = Firebase.firestore
    val epoch = WipeEpoch.currentData()
    // Asked before the fetch: the migration at the start may encrypt the document while it is on its way.
    val encryptedBefore = StartupPrefs.cloudMigrationDoneFor(uid)

    val userMapDeferred = CompletableDeferred<HashMap<String, Any>?>()
    FirebaseUtil.getUserDataFromFirestore(
        uid,
        db
    ) { result ->
        if (result.isFailure) Toasts.show(App.instance, Res.string.error_loading_data)
        userMapDeferred.complete(result.getOrNull())
    }

    // Bounded wait: a missing document / network failure must not
    // block the core thread forever.
    val userMap: HashMap<String, Any>? = try {
        withTimeout(60_000) {
            userMapDeferred.await()
        }
    } catch (e: TimeoutCancellationException) {
        FileLog.e(TAG, "Timed out waiting for the Firestore user document.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    if (userMap == null) {
        FileLog.e(TAG, "Firebase user document missing or unreadable.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    // The SDK byte fields (the cipher payload + salt) cross into the
    // cipher layer as plain byte arrays.
    if (!loadFromMap(FirebaseUtil.toPlainByteDoc(userMap), epoch, encryptedBefore, onArrived)) return false
    ServicePrefs.setCloudRevision(uid, FirebaseUtil.revisionOf(userMap))
    if (CoreCipher.migrationAction(userMap) == CoreCipher.MigrationAction.NONE) StartupPrefs.markCloudMigrationDone(uid)
    FileLog.i("FirebaseUtil", "User data loaded successfully")
    return true
}

/**
 * Loads the data from the fetched user document (the HashMap); [epoch] =
 * the [WipeEpoch] when the load was asked for: a wipe since then drops it.
 * [encryptedBefore]: see [CoreCipher.resolveDocPayload]. [onArrived] is
 * called before the model changes.
 */
internal suspend fun CoreService.loadFromMap(
    userMap: HashMap<String, Any>,
    epoch: Long,
    encryptedBefore: Boolean,
    onArrived: () -> Unit,
): Boolean {
    userMap.let {
        val appSettingsMap = it.mapAt("appSettings")
        if (appSettingsMap == null) {
            FileLog.e(TAG, "loadFromMap: appSettings missing in user document")
            errorCounter.post((errorCounter.value ?: 0) + 1)
            return false
        }
        val appSettings = AppSettings().fromHashMap(appSettingsMap)
        // The dbVersion gate runs on the CLEAR settings, before any
        // decrypt attempt.
        if (!appSettings.compareVersionsWithDefault()) {
            FileLog.e(TAG, "Version mismatch")
            return false
        }
        // The cipher layer, next to the version gate: a document with
        // the current cipher version is decrypted on the IO pool
        // (KDF/GCM must not run on the core thread); a document
        // WITHOUT cipher metadata is a legacy plaintext document and
        // reads through as it is, unless the account was encrypted before. Anything unreadable is an
        // explicit error state - never a partial load.
        val effective: Map<String, Any> = when (
            val resolved = withContext(Dispatchers.IO) {
                CoreCipher.resolveDocPayload(it, encryptedBefore) { keyModel, salt, iterations ->
                    FirebaseUtil.keyForDocMetadata(keyModel, salt, iterations)
                }
            }
        ) {
            is CoreCipher.DocPayloadResult.Ready -> resolved.payload
            is CoreCipher.DocPayloadResult.Unreadable -> {
                val text = getString(CloudMigration.textOf(resolved.reason))
                FileLog.e(TAG, "loadFromMap: cloud document unreadable: ${resolved.reason}")
                Toasts.show(App.instance, text, Toast.LENGTH_LONG)
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return false
            }
        }
        if (WipeEpoch.currentData() != epoch) {
            FileLog.i(TAG, "All data was deleted while the backup loaded; it is not restored.")
            return false
        }
        onArrived()
        (effective[CloudPayloadCodec.OWN_EXPORT] as? String)?.takeIf { e -> e.isNotBlank() }?.let { export ->
            return restoreFromExport(export)
        }
        hasCryptoTx = appSettings.hasCryptoTx == "true"
        hasCardTx = appSettings.hasCardTx == "true"
        val dbWallets = effective.mapListAt("wallets")
        val dbOutsideWallets = effective.mapListAt("outsideWallets")
        val dbTransactions = effective.mapListAt("transactions")
        val dbCardWallets = effective.mapListAt("cardWallets")
        val dbCardTransactions = effective.mapListAt("cardTransactions")

        AppTypePrefs.useStrictType = appSettings.useStrictType

        if (dbCardWallets.isNullOrEmpty() && dbCardTransactions.isNullOrEmpty()) {
            hasCardTx = false
        }
        if (dbWallets.isNullOrEmpty() && dbOutsideWallets.isNullOrEmpty() && dbTransactions.isNullOrEmpty()) {
            hasCryptoTx = false
        }
        if (!hasCryptoTx && !hasCardTx) {
            // Nothing to put in the model's place: it stays, with its files.
            FileLog.w(TAG, "loadFromMap: the cloud document holds no rows")
            checkAndSetModes()
            Toasts.show(App.instance, Res.string.cloud_restore_empty, Toast.LENGTH_LONG)
            return false
        }
        if (!isCoreInitialized) {
            // The C++ core is the only restore path: without the native
            // library the cloud document cannot be applied.
            FileLog.e(TAG, "Cloud restore needs the C++ core, which is unavailable.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
            return false
        }

        fun walletXml(entry: Map<String, *>, isCard: Boolean) =
            WalletXmlSerializer().serializeToXml(WalletData.fromWallet(walletFromCloud(entry, isCard)))
        fun transactionXml(entry: Map<String, *>, isCard: Boolean) =
            TransactionData.fromTransaction(transactionFromCloud(entry, isCard)).toXml()

        // Built before the core is cleared: a row that fails to convert
        // must not leave an emptied core behind.
        val cryptoTxXml = if (hasCryptoTx) dbTransactions.orEmpty().map { transactionXml(it, false) } else emptyList()
        val cryptoWalletXml = if (hasCryptoTx) {
            (dbWallets.orEmpty() + dbOutsideWallets.orEmpty()).map { walletXml(it, false) }
        } else {
            emptyList()
        }
        val cardWalletXml = if (hasCardTx) dbCardWallets.orEmpty().map { walletXml(it, true) } else emptyList()
        val cardTxXml = if (hasCardTx) dbCardTransactions.orEmpty().map { transactionXml(it, true) } else emptyList()

        // "" on purpose: a live Firebase import must start from an empty
        // core, never from the fast-start save state. The set*Data calls
        // are pure appenders, so clearAll() makes the restore REPLACE the
        // live state; it must come AFTER init() (it throws when no
        // TransactionManager exists; init on an initialized core is a no-op).
        if (hasCryptoTx || hasCardTx) {
            init(logFilePath, "")
            clearAll()
        }
        if (hasCryptoTx) {
            setTransactionData(cryptoTxXml.toTypedArray())
            setWalletData(cryptoWalletXml.toTypedArray())
        }
        cardWalletXml.forEach { setCardWalletData(arrayOf(it)) }
        cardTxXml.forEach { setCardTransactionData(arrayOf(it)) }
        isInitialized = true
        isRunning = true
    }
    return true
}

/** The history file a cloud restore writes the document's export to. */
internal const val CLOUD_EXPORT_FILE = "cloud-backup.csv"

/** The last restore came back through the document's export (cpp-core thread only). */
private var restoredFromExport = false

/**
 * The cloud document's own export becomes a model file and is imported
 * like the user's own export: every row field and the balance sheet come
 * back, and the next start rebuilds from the file. Runs on the cpp-core
 * thread.
 */
private fun CoreService.restoreFromExport(export: String): Boolean {
    if (!isCoreInitialized) {
        FileLog.e(TAG, "Cloud restore needs the C++ core, which is unavailable.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    val file = Path(AppDirs.filesDir, CLOUD_EXPORT_FILE)
    // The model may stand on an earlier restore's file: kept until this one is in.
    val before = if (file.exists()) file.readBytes() else null
    try {
        writeCloudExport(file, export)
    } catch (e: IOException) {
        FileLog.e(TAG, "Writing the cloud export failed: $e")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    // The core keeps a non-empty local sheet over the document's (it may be
    // newer): read before the import whether that will happen, to say so.
    val sheetKept = OwnExportSheet.userEntries(export).isNotEmpty() &&
        OwnExportSheet.userEntries(CoreService.csvExport().orEmpty()).isNotEmpty()
    ImportPrefs.setFileType(CLOUD_EXPORT_FILE, AppType.OwnExport)
    val restored = handleImport(null, CLOUD_EXPORT_FILE, AppType.OwnExport.ordinal)
    if (!restored) {
        FileLog.w(TAG, "Cloud restore: the document's export was refused, the model stays")
        runCatching { if (before != null) file.writeAtomic(before) else file.delete() }
    }
    restoredFromExport = restored
    if (restored) FileLog.i(TAG, "Cloud restore: the full model came back from the document's export")
    if (restored && sheetKept) {
        Toasts.show(App.instance, Res.string.cloud_restore_sheet_kept, Toast.LENGTH_LONG)
    }
    return restored
}

/**
 * Writes the restored [export]. The user asked for the file again: a swipe
 * whose undo time still runs must not delete the new one.
 */
internal fun writeCloudExport(file: Path, export: String) {
    ImportDispatch.pendingDeletes.callOff(file.name)
    file.writeAtomic(export)
}

/** The Firebase [CloudSync]. */
object FirebaseCloudSync : CloudSync {
    override suspend fun load(service: CoreService, onArrived: () -> Unit) = service.handleLoadFromCloud(onArrived)

    override suspend fun save(service: CoreService, replace: Boolean) = service.handleSaveDataToFirebase(replace)
}
