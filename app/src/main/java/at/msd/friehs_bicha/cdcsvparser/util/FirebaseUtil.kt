package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.core.CloudSaveResult
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_loading_data
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.firestore
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Firebase helpers.
 *
 * All Firestore work is callback based: the old versions "returned" a map
 * that could only be empty (the listener filled a local variable after the
 * function returned) and callers hid the race with Thread.sleep(...),
 * which blocked the calling thread and only sometimes worked.
 */
class FirebaseUtil(private val context: Context) {

    companion object {
        /**
         * Fetches the user document. The callback receives a non-null
         * [Result] in every case: success with the document data (an empty
         * map if the document has no fields), or a failure when the
         * document does not exist / the request failed.
         */
        fun getUserDataFromFirestore(
            uid: String,
            db: FirebaseFirestore,
            callbackMethod: (Result<HashMap<String, Any>>) -> Unit
        ) {
            db.collection("user").document(uid).get()
                .addOnSuccessListener { document ->
                    if (document != null && document.exists()) {
                        callbackMethod(
                            Result.success(
                                (document.data as? HashMap<String, Any>) ?: hashMapOf()
                            )
                        )
                    } else {
                        FileLog.i("FirebaseUtil", "User document does not exist: $uid")
                        callbackMethod(
                            Result.failure(NoSuchElementException("User document does not exist: $uid"))
                        )
                    }
                }
                .addOnFailureListener { exception ->
                    Toasts.show(App.instance, Res.string.error_loading_data)
                    FileLog.e("FirebaseUtil", "Error getting documents: $exception")
                    callbackMethod(Result.failure(exception))
                }
        }

        /**
         * Normalizes a fetched document for the cipher layer: the SDK
         * returns byte fields as [Blob], the cipher reads plain byte
         * arrays. One level is the whole surface - the cipher fields sit
         * top level, and no other field of this document is a byte field.
         */
        fun toPlainByteDoc(userMap: Map<String, Any>): HashMap<String, Any> {
            val out = HashMap<String, Any>(userMap.size)
            for ((field, value) in userMap) {
                out[field] = (value as? Blob)?.toBytes() ?: value
            }
            return out
        }

        /**
         * Resolves the local key for a document's key metadata from
         * device + settings: the device-bound keystore key, or the key
         * derived from [password] (default: the stored cloud password).
         * null = the device has no key for this document (the explicit
         * "cannot read" state, the documented fallback is wipe + re-import).
         */
        fun keyForDocMetadata(
            keyModel: String,
            kdfSalt: ByteArray?,
            kdfIterations: Int?,
            password: String = ServicePrefs.cloudPassword,
        ): SecretKey? = when (keyModel) {
            CoreCipher.KEY_MODEL_KEYSTORE -> CoreCipher.getOrCreateKeystoreKey()

            CoreCipher.KEY_MODEL_PASSWORD -> {
                if (password.isEmpty() || kdfSalt == null || kdfIterations == null) {
                    null
                } else {
                    CoreCipher.derivePasswordKey(password, kdfSalt, kdfIterations)
                }
            }

            else -> null
        }

        /**
         * Assembles the full user document for an encrypted upload:
         * `appSettings` (the compatibility gate, in the clear by design)
         * + the payload ciphertext + the cipher metadata (version, key
         * model, a fresh random salt + the iteration count for the
         * password model). The key model comes from the settings
         * preference; [password] overrides the stored one (a password
         * change writes under the new one before storing it).
         *
         * @throws IllegalStateException when the device has no key for
         * the selected model (e.g. empty password while in password
         * mode).
         */
        fun buildEncryptedUserDoc(
            appSettings: HashMap<String, Any>,
            payload: Map<String, Any?>,
            password: String? = null,
        ): HashMap<String, Any> {
            val keyModel = ServicePrefs.cloudKeyModel
            val kdfSalt: ByteArray? =
                if (keyModel == CoreCipher.KEY_MODEL_PASSWORD) CoreCipher.randomKdfSalt() else null
            val kdfIterations: Int? =
                if (kdfSalt != null) CoreCipher.KDF_ITERATIONS else null
            val key = keyForDocMetadata(
                keyModel,
                kdfSalt,
                kdfIterations,
                password ?: ServicePrefs.cloudPassword,
            )
                ?: throw IllegalStateException("no local encryption key for model: $keyModel")
            val doc = HashMap<String, Any>()
            doc["appSettings"] = appSettings
            doc.putAll(
                CoreCipher.buildEncryptedDocFields(payload, key, keyModel, kdfSalt, kdfIterations)
            )
            return doc
        }

        /**
         * Wraps the top-level byte arrays for the SDK write path (the
         * cipher fields: payload + KDF salt); everything else passes
         * through unchanged.
         */
        fun toSdkByteDoc(docFields: HashMap<String, Any>): HashMap<String, Any> {
            val out = HashMap<String, Any>(docFields.size)
            for ((field, value) in docFields) {
                out[field] = (value as? ByteArray)?.let { Blob.fromBytes(it) } ?: value
            }
            return out
        }

        /** The revision a document names, "" = written before revisions existed. */
        fun revisionOf(doc: Map<String, Any?>): String =
            (doc["appSettings"] as? Map<*, *>)?.get("revision") as? String ?: ""

        /**
         * Replaces the user document in a transaction: read, ask
         * [mayReplace] (the stored revision, null = no document), write. A
         * transaction needs the server, so nothing is queued offline.
         */
        suspend fun replaceUserDoc(
            uid: String,
            db: FirebaseFirestore,
            docFields: HashMap<String, Any>,
            mayReplace: (revision: String?) -> Boolean,
        ): CloudSaveResult {
            val doc = db.collection("user").document(uid)
            val toWrite = toSdkByteDoc(docFields)
            val result = CompletableDeferred<CloudSaveResult>()
            db.runTransaction { t ->
                val stored = t.get(doc)
                val allowed = mayReplace(if (stored.exists()) revisionOf(stored.data.orEmpty()) else null)
                if (allowed) t.set(doc, toWrite)
                allowed
            }.addOnCompleteListener { done ->
                val error = done.exception
                if (error != null) FileLog.e("FirebaseUtil", "Cloud save failed: $error")
                result.complete(
                    when {
                        error is FirebaseFirestoreException && error.code in NO_CONNECTION -> CloudSaveResult.OFFLINE
                        !done.isSuccessful -> CloudSaveResult.FAILED
                        done.result -> CloudSaveResult.WRITTEN
                        else -> CloudSaveResult.NOT_LOADED_HERE
                    },
                )
            }
            return withTimeoutOrNull(SAVE_TIMEOUT_MS) { result.await() } ?: CloudSaveResult.OFFLINE
        }

        private const val SAVE_TIMEOUT_MS = 60_000L

        private val NO_CONNECTION = setOf(
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        )

        /**
         * Writes the user document with a single `set` (no field merge: an
         * encrypted payload makes partial documents meaningless) and
         * reports the result via toast + log. The SDK's byte type is
         * [Blob]: raw `byte[]` values are rejected by `set` ("Arrays are
         * not supported"), so the cipher fields (payload + KDF salt)
         * cross the SDK boundary wrapped.
         */
        fun writeUserDoc(
            uid: String,
            db: FirebaseFirestore,
            docFields: HashMap<String, Any>,
            context: Context,
            successMessage: String,
            errorMessage: String,
        ): Task<Void> {
            val toWrite = toSdkByteDoc(docFields)
            val task = db.collection("user").document(uid).set(toWrite)
            task.addOnCompleteListener { completed ->
                if (completed.isSuccessful) {
                    Toast.makeText(context, successMessage, Toast.LENGTH_SHORT).show()
                    FileLog.i("FirebaseUtil", successMessage)
                } else {
                    Toast.makeText(context, errorMessage, Toast.LENGTH_SHORT).show()
                    FileLog.e("FirebaseUtil", "Error: ${completed.exception}")
                }
            }
            return task
        }
    }
}

// ----------------------------------------------------------------------
// Document-shape helpers (shared by the two writers)
// ----------------------------------------------------------------------
