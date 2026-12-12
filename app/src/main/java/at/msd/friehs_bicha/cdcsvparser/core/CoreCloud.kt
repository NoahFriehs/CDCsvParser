package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCryptoTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCardTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.user
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.logFilePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.savePath
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isRunning
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletNames
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isInitialized
import at.msd.friehs_bicha.cdcsvparser.App
import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppSettings
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.Toasts
import at.msd.friehs_bicha.cdcsvparser.wallet.CDCWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletData
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletXmlSerializer
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import com.google.firebase.Firebase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.IOException
import java.util.function.Consumer


private const val TAG = "CoreService"

/**
 * Saves the data to Firebase
 */
internal suspend fun CoreService.handleSaveDataToFirebase() {
    user = FirebaseAuth.getInstance().currentUser
    if (user == null) {
        FileLog.e(TAG, "User is null")
        return
    }

    //wait until walletNames is set (bounded, so we can never spin forever)
    try {
        withTimeout(30_000) {
            while (walletNames.value == null) {
                FileLog.v(TAG, "Waiting for walletNames to be set.")
                delay(500)
            }
        }
    } catch (e: TimeoutCancellationException) {
        FileLog.e(TAG, "Timed out waiting for walletNames to be set.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return
    }

    CoreService.saveToFireBase()
}

/**
 * Loads the data from Firebase
 */
internal suspend fun CoreService.handleLoadFromCloud() {
    // A failed load leaves the live model as it was: its file list and
    // combined selection still describe it.
    restoredFromExport = false
    if (!loadFromFirebase()) return
    // A document with the app's export was imported as a model file (the
    // import set the file record and saved); one without restored rows only.
    if (restoredFromExport) return
    replaceClearsCombinedState()
    provideDataToActivity()
    // The restored model is the fast-start state from now on: without the
    // save the next cold start loads the model it replaced.
    checkAndSetModes()
    if (!save(savePath)) FileLog.w(TAG, "Saving the restored C++ state failed.")
}

/**
 * Loads the data from Firebase.
 * Runs the (JNI-touching) loadFromMap on the cpp-core thread by
 * suspending here instead of hopping to the Firestore callback thread.
 */
internal suspend fun CoreService.loadFromFirebase(): Boolean {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    if (uid == null) {
        FileLog.e(TAG, "loadFromFirebase: user is null")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    val db = Firebase.firestore

    val userMapDeferred = CompletableDeferred<HashMap<String, Any>?>()
    FirebaseUtil.getUserDataFromFirestore(
        uid,
        db
    ) { result ->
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
    if (!loadFromMap(FirebaseUtil.toPlainByteDoc(userMap))) return false
    FileLog.i("FirebaseUtil", "User data loaded successfully")
    return true
}

/**
 * Loads the data from the fetched user document (the HashMap).
 */
internal suspend fun CoreService.loadFromMap(userMap: HashMap<String, Any>): Boolean {
    userMap.let {
        @Suppress("UNCHECKED_CAST") // Firestore maps: the generics are erased
        val appSettingsMap = it["appSettings"] as? HashMap<String, Any>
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
        // reads through exactly as before. Anything unreadable is an
        // explicit error state - never a partial load.
        val effective: Map<String, Any> = when (
            val resolved = withContext(Dispatchers.IO) {
                CoreCipher.resolveDocPayload(it) { keyModel, salt, iterations ->
                    FirebaseUtil.keyForDocMetadata(keyModel, salt, iterations)
                }
            }
        ) {
            is CoreCipher.DocPayloadResult.Ready -> resolved.payload
            is CoreCipher.DocPayloadResult.Unreadable -> {
                val text = if (resolved.reason == CoreCipher.UnreadableReason.CIPHER_TOO_NEW) {
                    App.instance.getString(R.string.cloud_cipher_too_new)
                } else {
                    App.instance.getString(R.string.cloud_cannot_decrypt)
                }
                FileLog.e(TAG, "loadFromMap: cloud document unreadable: ${resolved.reason}")
                Toasts.show(App.instance, text, Toast.LENGTH_LONG)
                errorCounter.post((errorCounter.value ?: 0) + 1)
                return false
            }
        }
        (effective[CloudPayloadCodec.OWN_EXPORT] as? String)?.takeIf { e -> e.isNotBlank() }?.let { export ->
            return restoreFromExport(export)
        }
        hasCryptoTx = appSettings.hasCryptoTx == "true"
        hasCardTx = appSettings.hasCardTx == "true"
        // Firestore lists of maps: the generics are erased, only the list
        // class is checked.
        @Suppress("UNCHECKED_CAST")
        val dbWallets = effective["wallets"] as? ArrayList<HashMap<String, *>>
        @Suppress("UNCHECKED_CAST")
        val dbOutsideWallets = effective["outsideWallets"] as? ArrayList<HashMap<String, *>>
        @Suppress("UNCHECKED_CAST")
        val dbTransactions = effective["transactions"] as? ArrayList<HashMap<String, *>>
        @Suppress("UNCHECKED_CAST")
        val dbCardWallets = effective["cardWallets"] as? ArrayList<HashMap<String, *>>
        @Suppress("UNCHECKED_CAST")
        val dbCardTransactions = effective["cardTransactions"] as? ArrayList<HashMap<String, *>>

        PreferenceHelper.setUseStrictType(
            App.instance,
            appSettings.useStrictType
        )

        if (dbCardWallets.isNullOrEmpty() && dbCardTransactions.isNullOrEmpty()) {
            hasCardTx = false
        }
        if (dbWallets.isNullOrEmpty() && dbOutsideWallets.isNullOrEmpty() && dbTransactions.isNullOrEmpty()) {
            hasCryptoTx = false
        }

        if (hasCryptoTx) {
            when (isCoreInitialized) {
                true -> {
                    val txXMl = mutableListOf<String>()
                    val walletXml = mutableListOf<String>()

                    dbTransactions?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        txXMl.add(
                            TransactionData.fromTransaction(Transaction.fromDb(hashMap)).toXml()
                        )
                    })
                    dbWallets?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        walletXml.add(
                            WalletXmlSerializer().serializeToXml(
                                WalletData.fromWallet(
                                    CDCWallet.fromDb(hashMap)
                                )
                            )
                        )
                    })
                    dbOutsideWallets?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        walletXml.add(
                            WalletXmlSerializer().serializeToXml(
                                WalletData.fromWallet(
                                    CDCWallet.fromDb(hashMap)
                                )
                            )
                        )
                    })

                    val dataArray = Array<String>(txXMl.size) { i -> txXMl[i] }
                    val walletArray = Array<String>(walletXml.size) { i -> walletXml[i] }

                    init(logFilePath, "")
                    // The set*Data calls below are pure appenders: clear first, so
                    // the restore REPLACES the live core state. The order is
                    // load-bearing: clearAll() throws (DataHolder has no
                    // TransactionManager yet) when no TM exists, so init() must
                    // run first - on an initialized core it is a no-op.
                    clearAll()

                    setTransactionData(dataArray)
                    setWalletData(walletArray)

                }

                false -> {
                    // The island rehydrate is retired with the standard
                    // escape switch: without the native library the cloud
                    // document cannot be applied - the guarded refusal.
                    FileLog.e(TAG, "Cloud restore needs the C++ core, which is unavailable.")
                    errorCounter.post((errorCounter.value ?: 0) + 1)
                    return false
                }
            }
        }
        if (hasCardTx && hasCryptoTx) {
            when (isCoreInitialized) {
                true -> {
                    dbCardWallets?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        setCardWalletData(
                            arrayOf(
                                WalletXmlSerializer().serializeToXml(
                                    WalletData.fromWallet(
                                        CroCardWallet.fromDb(
                                            hashMap
                                        )
                                    )
                                )
                            )
                        )
                    })
                    dbCardTransactions?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        setCardTransactionData(
                            arrayOf(
                                TransactionData.fromTransaction(
                                    CroCardTransaction.fromDb(
                                        hashMap
                                    )
                                ).toXml()
                            )
                        )
                    })
                }

                // Unreachable: the crypto half above already refused
                // the restore when the core is unavailable.
                false -> {}
            }
        }
        // Card data alone: with crypto next to it the branch above already
        // added the card half, and the clearAll below would drop the crypto.
        if (hasCardTx && !hasCryptoTx) {
            when (isCoreInitialized) {
                true -> {

                    // "" on purpose: a live Firebase import must start
                    // from an empty core, never from the fast-start
                    // save state. clearAll() enforces it - the set*Data
                    // calls below are pure appenders, and it must come
                    // AFTER init() (it throws when no TM exists; init on
                    // an initialized core is a no-op).
                    init(logFilePath, "")
                    clearAll()

                    dbCardWallets?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        setCardWalletData(
                            arrayOf(
                                WalletXmlSerializer().serializeToXml(
                                    WalletData.fromWallet(
                                        CroCardWallet.fromDb(
                                            hashMap
                                        )
                                    )
                                )
                            )
                        )
                    })
                    dbCardTransactions?.forEach(Consumer { hashMap: java.util.HashMap<String, *> ->
                        setCardTransactionData(
                            arrayOf(
                                TransactionData.fromTransaction(
                                    CroCardTransaction.fromDb(
                                        hashMap
                                    )
                                ).toXml()
                            )
                        )
                    })
                }

                false -> {
                    // The C++ core is the only card path: without it the
                    // cloud document cannot be applied - the guarded
                    // refusal (the old island rehydrate is retired).
                    FileLog.e(TAG, "Cloud restore needs the C++ core, which is unavailable.")
                    errorCounter.post((errorCounter.value ?: 0) + 1)
                    return false
                }
            }
        }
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
    try {
        File(App.instance.filesDir, CLOUD_EXPORT_FILE).writeText(export)
    } catch (e: IOException) {
        FileLog.e(TAG, "Writing the cloud export failed: $e")
        errorCounter.post((errorCounter.value ?: 0) + 1)
        return false
    }
    // The core keeps a non-empty local sheet over the document's (it may be
    // newer): read before the import whether that will happen, to say so.
    val sheetKept = OwnExportSheet.lines(export).isNotEmpty() &&
        OwnExportSheet.lines(CoreService.csvExport().orEmpty()).isNotEmpty()
    PreferenceHelper.setFileType(App.instance, CLOUD_EXPORT_FILE, AppType.OwnExport)
    handleImport(null, CLOUD_EXPORT_FILE, AppType.OwnExport.ordinal)
    val restored = PreferenceHelper.getModelFiles(App.instance) == listOf(CLOUD_EXPORT_FILE)
    restoredFromExport = restored
    if (restored) FileLog.i(TAG, "Cloud restore: the full model came back from the document's export")
    if (restored && sheetKept) {
        Toasts.show(App.instance, App.instance.getString(R.string.cloud_restore_sheet_kept), Toast.LENGTH_LONG)
    }
    return restored
}
