package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppSettings
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.transactions.CCDBTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.DBTransaction
import at.msd.friehs_bicha.cdcsvparser.util.CloudPayloadCodec
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.FirebaseUtil
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.Toasts
import at.msd.friehs_bicha.cdcsvparser.wallet.CCDBWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.DBWallet
import at.msd.friehs_bicha.cdcsvparser.util.buildCollectionsMap
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import com.google.firebase.Firebase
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
 * the IO pool - never on the core thread.
 */
internal suspend fun CoreService.Companion.saveToFireBase() {
    val uid = FirebaseAuth.getInstance().currentUser?.uid
    if (uid == null) {
        FileLog.e(TAG, "saveToFireBase: user is null")
        Toasts.show(App.instance, R.string.error_saving_data)
        return
    }
    val appSettings = AppSettings(
        uid,
        PreferenceHelper.getSelectedType(App.instance),
        PreferenceHelper.getUseStrictType(App.instance)
    )
    if (hasCardTx) appSettings.hasCardTx = "true"
    if (hasCryptoTx) appSettings.hasCryptoTx = "true"

    try {
        val ownExport = csvExport()
        val docFields = withContext(Dispatchers.IO) {
            val dbWallets = java.util.ArrayList<DBWallet>()
            val dbOutsideWallets = java.util.ArrayList<DBWallet>()
            val dbCardWallets = java.util.ArrayList<CCDBWallet>()
            val dbTransactions = java.util.ArrayList<DBTransaction>()
            val cardTransactions = java.util.ArrayList<CCDBTransaction>()
            walletsFeed.value?.forEach { dbWallets.add(DBWallet(it)) }
            outsideWalletsFeed.value?.forEach { dbOutsideWallets.add(DBWallet(it)) }
            cardWalletsFeed.value?.forEach { dbCardWallets.add(CCDBWallet(it)) }
            transactionsFeed.value?.forEach { dbTransactions.add(DBTransaction(it)) }
            cardTransactionsFeed.value?.forEach {
                cardTransactions.add(CCDBTransaction(it))
            }
            val collections = buildCollectionsMap(
                dbWallets, dbOutsideWallets, dbTransactions, dbCardWallets, cardTransactions
            )
            FirebaseUtil.buildEncryptedUserDoc(appSettings.toHashMap(), withOwnExport(collections, ownExport))
        }
        FirebaseUtil.writeUserDoc(
            uid,
            Firebase.firestore,
            docFields,
            App.instance,
            App.instance.getString(R.string.data_saved_successfully),
            App.instance.getString(R.string.error_saving_data),
        )
    } catch (e: Exception) {
        FileLog.e(TAG, "saveToFireBase: failed to build the encrypted document: ${e.message}")
        Toasts.show(App.instance, R.string.error_saving_data)
    }
}

/** A Firestore document holds at most 1 MiB; the encrypted payload stays below this. */
private const val PAYLOAD_LIMIT_BYTES = 900_000

/**
 * [collections] + the app's own export: a restore rebuilds the full model
 * from the export. When both would not fit one document the collections
 * (only older versions read them) are left empty.
 */
internal fun withOwnExport(collections: HashMap<String, Any>, ownExport: String?): HashMap<String, Any> {
    if (ownExport.isNullOrEmpty()) return collections
    val full = HashMap(collections).apply { this[CloudPayloadCodec.OWN_EXPORT] = ownExport }
    if (CloudPayloadCodec.encodePayload(full).size <= PAYLOAD_LIMIT_BYTES) return full
    FileLog.w(TAG, "Cloud save: the document carries the export only (the collections would not fit)")
    return HashMap<String, Any>().apply {
        CoreCipher.PAYLOAD_COLLECTIONS.forEach { this[it] = java.util.ArrayList<Any>() }
        this[CloudPayloadCodec.OWN_EXPORT] = ownExport
    }
}
