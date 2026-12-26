package at.msd.friehs_bicha.cdcsvparser.util

import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.core.CloudBackup
import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.core.CloudSaveResult
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_cannot_decrypt
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_cipher_too_new
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_key_unavailable
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_not_encrypted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_wrong
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_reencrypt_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_reencrypt_offline
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_reencrypt_success
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.StringResource

/**
 * Cloud-document maintenance runs (both are best-effort and NEVER
 * destroy the document: a write happens only after the payload was
 * fully resolved and encoded, so a failed run leaves the document
 * exactly as found).
 *
 * [runFirstLaunchMigration] - once per install (flag-backed): a signed-
 * in user whose cloud document is still a LEGACY plaintext document
 * (no cipher metadata) gets it re-written under the key model in force
 * - re-ENCRYPT only, the plaintext is already readable, so no decrypt
 * is needed. Documents that are already encrypted, or that cannot be
 * read, are left alone: the restore funnel reports the explicit
 * "unreadable" state where the data is fetched (the wipe + re-import
 * fallback), and the one-shot flag is set either way so the start-up
 * check does not retry forever.
 *
 * [reEncrypt] - on a key change in the settings (the new key is passed in
 * and stored only once the write landed): fetch-old -> read under the OLD
 * credentials (the document's own key metadata, but the supplied
 * pre-change password for the password model) -> write under the NEW key,
 * so there is no window in which the document is unreadable to its owner
 * on another device or a fresh install.
 *
 * Both read from the server and write in a transaction that takes only
 * the document they read: a newer one from another device is never
 * replaced by an older copy, and nothing is queued offline.
 */
object CloudMigration {

    private const val TAG = "CloudMigration"

    /** Bounded: maintenance must not pin a start-up coroutine forever. */
    private const val FETCH_TIMEOUT_MS = 60_000L

    /** What a maintenance run did (log-first; only the re-encrypt run toasts). */
    enum class Outcome {
        /** The one-shot flag was already set (no repeat run). */
        ALREADY_DONE,
        /** No signed-in user at this moment - retried on the next start. */
        SIGNED_OUT,
        /** The document does not exist (or the fetch failed) - retried. */
        NO_DOCUMENT,
        /** The document already carries the current cipher version. */
        NOTHING_ENCRYPTED,
        /** The document was re-written under the key model in force. */
        RE_ENCRYPTED,
        /** The document exists but is not readable - logged (and toasted
         * in the switch run); the restore funnel surfaces it where the
         * data is fetched. */
        UNREADABLE,
        /** No local key for the write (e.g. empty password in password
         * mode) - retriable on the next start. */
        FAILED,
        /** The document could not be fetched (offline, server error) -
         * it may exist under the old credentials. */
        FETCH_FAILED,
        /** The document is already under the new password (nothing written). */
        ALREADY_UNDER_NEW;

        /** After this outcome the cloud holds no document under another key. */
        val keyLanded: Boolean
            get() = this == RE_ENCRYPTED || this == SIGNED_OUT || this == NO_DOCUMENT || this == ALREADY_UNDER_NEW
    }

    /**
     * The one-shot, post-update start-up check (called from
     * `App.onCreate` on the IO pool): re-encrypts a legacy PLAINTEXT
     * cloud document under the key model in force. The flag is set
     * only after the document was seen and handled (or left alone on
     * purpose) - a signed-out start or a failed fetch simply retries
     * on the next launch.
     */
    suspend fun runFirstLaunchMigration(): Outcome = CloudBackup.exclusive { encryptLegacyDocument() }

    private suspend fun encryptLegacyDocument(): Outcome {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            FileLog.i(TAG, "Migration: not signed in, retrying on the next start")
            return Outcome.SIGNED_OUT
        }
        // Per account: a second one on this phone can have an old document too.
        if (StartupPrefs.cloudMigrationDoneFor(user.uid)) return Outcome.ALREADY_DONE
        val doc = fetchUserDoc(user.uid)?.let { FirebaseUtil.toPlainByteDoc(it) }
        if (doc == null) {
            FileLog.i(TAG, "Migration: no document (or fetch failed), retrying on the next start")
            return Outcome.NO_DOCUMENT
        }
        when (CoreCipher.migrationAction(doc)) {
            CoreCipher.MigrationAction.NONE -> {
                StartupPrefs.markCloudMigrationDone(user.uid)
                FileLog.i(TAG, "Migration: document already encrypted (no action)")
                return Outcome.NOTHING_ENCRYPTED
            }

            CoreCipher.MigrationAction.UNREADABLE -> {
                // "Too new" or malformed cipher metadata: it cannot be
                // re-written (a re-encrypt needs a readable document),
                // and the restore funnel says the true thing where the
                // data is fetched.
                StartupPrefs.markCloudMigrationDone(user.uid)
                FileLog.e(TAG, "Migration: document unreadable (cipher metadata); the restore funnel will surface it")
                return Outcome.UNREADABLE
            }

            CoreCipher.MigrationAction.RE_ENCRYPT -> {
                val appSettings = doc.mapAt("appSettings")
                val payload = CoreCipher.legacyPayloadFromDoc(doc)
                if (appSettings == null || payload == null) {
                    // A shape this app never wrote (no settings or a
                    // non-list collection): the restore path cannot use
                    // it either - never write over a guess.
                    StartupPrefs.markCloudMigrationDone(user.uid)
                    FileLog.e(TAG, "Migration: legacy document without a usable payload (settings/collections malformed); left alone")
                    return Outcome.UNREADABLE
                }
                val key = CloudKey(ServicePrefs.cloudKeyModel, ServicePrefs.cloudPassword)
                val outcome = write(user.uid, FirebaseUtil.revisionOf(doc), appSettings, payload, key)
                if (outcome == Outcome.RE_ENCRYPTED) {
                    StartupPrefs.markCloudMigrationDone(user.uid)
                    FileLog.i(TAG, "Migration: legacy document re-encrypted under the key model in force")
                } else {
                    FileLog.w(TAG, "Migration: not re-encrypted ($outcome); retrying on the next start")
                }
                return outcome
            }
        }
    }

    /**
     * Reads the current document under the OLD credentials and writes it
     * under [key], which the settings do not hold yet. [oldPassword] is the
     * password the document was written with; it only matters for a document
     * whose own key metadata says "password". Signed out / no document:
     * nothing exists to update. A document that cannot be read is surfaced
     * with a toast and left exactly as found.
     */
    suspend fun reEncrypt(oldPassword: String, key: CloudKey): Outcome {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            FileLog.i(TAG, "Re-encrypt: not signed in, nothing on file to update")
            return Outcome.SIGNED_OUT
        }
        val fetched = fetchUserDocResult(user.uid)
        if (fetched.isFailure) {
            toastReEncryptFailure("fetch failed: ${fetched.exceptionOrNull()?.message}", Res.string.cloud_reencrypt_offline)
            return Outcome.FETCH_FAILED
        }
        val doc = fetched.getOrNull()?.let { FirebaseUtil.toPlainByteDoc(it) }
        if (doc == null) {
            FileLog.i(TAG, "Re-encrypt: no document, nothing to update")
            return Outcome.NO_DOCUMENT
        }
        val appSettings: HashMap<String, Any>
        val payload: Map<String, Any>
        when (CoreCipher.decideDocCipher(doc[CoreCipher.FIELD_CIPHER_VERSION])) {
            CoreCipher.DocCipherDecision.PlaintextLegacy -> {
                if (StartupPrefs.cloudMigrationDoneFor(user.uid)) {
                    // Encrypting it here would make a planted document look like the user's own.
                    toastReEncryptFailure("plaintext document on an encrypted account", textOf(CoreCipher.UnreadableReason.NOT_ENCRYPTED))
                    return Outcome.UNREADABLE
                }
                val settings = doc.mapAt("appSettings")
                val legacy = CoreCipher.legacyPayloadFromDoc(doc)
                if (settings == null || legacy == null) {
                    toastReEncryptFailure("legacy document without a usable payload")
                    return Outcome.UNREADABLE
                }
                appSettings = settings
                payload = legacy
            }

            is CoreCipher.DocCipherDecision.CiphertextTooNew,
            is CoreCipher.DocCipherDecision.CiphertextMalformed -> {
                // A newer build's document: the restore funnel carries
                // the "too new" text; a re-encrypt would lose it.
                toastReEncryptFailure("document is not readable by this version", Res.string.cloud_cipher_too_new)
                return Outcome.UNREADABLE
            }

            CoreCipher.DocCipherDecision.CiphertextCurrent -> {
                when (
                    val resolved = CoreCipher.resolveDocPayload(doc) { model, salt, iterations ->
                        // Under the key the DOCUMENT records - but the
                        // pre-change password (the settings may already
                        // hold the new one by the time this runs).
                        when (model) {
                            CoreCipher.KEY_MODEL_KEYSTORE -> CoreCipher.existingKeystoreKey()

                            CoreCipher.KEY_MODEL_PASSWORD -> if (
                                oldPassword.isEmpty() || salt == null || iterations == null
                            ) {
                                null
                            } else {
                                CoreCipher.derivePasswordKey(oldPassword, salt, iterations)
                            }

                            else -> null
                        }
                    }
                ) {
                    is CoreCipher.DocPayloadResult.Ready -> {
                        val settings = resolved.payload.mapAt("appSettings")
                        if (settings == null) {
                            toastReEncryptFailure("document without appSettings")
                            return Outcome.UNREADABLE
                        }
                        appSettings = settings
                        payload = resolved.payload
                    }

                    is CoreCipher.DocPayloadResult.Unreadable -> {
                        if (key.model == CoreCipher.KEY_MODEL_PASSWORD && readableUnder(doc, key.password)) {
                            // The typed password is the one the document is
                            // already under (a new install entering it).
                            FileLog.i(TAG, "Re-encrypt: the document is already under the typed password")
                            return Outcome.ALREADY_UNDER_NEW
                        }
                        toastReEncryptFailure(resolved.reason.name.lowercase(), textOf(resolved.reason))
                        return Outcome.UNREADABLE
                    }
                }
            }
        }
        val outcome = write(user.uid, FirebaseUtil.revisionOf(doc), appSettings, payload, key)
        when (outcome) {
            Outcome.RE_ENCRYPTED -> {
                StartupPrefs.markCloudMigrationDone(user.uid)
                Toasts.show(App.instance, Res.string.cloud_reencrypt_success)
            }
            Outcome.FETCH_FAILED -> toastReEncryptFailure("offline", Res.string.cloud_reencrypt_offline)
            else -> toastReEncryptFailure("not written")
        }
        return outcome
    }

    /**
     * Builds the encrypted document under [key] (a fresh random salt for the
     * password model) and writes it over the one that was read ([revision]).
     * RE_ENCRYPTED only when the write LANDED.
     */
    private suspend fun write(
        uid: String,
        revision: String,
        appSettings: HashMap<String, Any>,
        payload: Map<String, Any>,
        key: CloudKey,
    ): Outcome {
        val docFields = try {
            FirebaseUtil.buildEncryptedUserDoc(appSettings, payload, key)
        } catch (e: Exception) {
            FileLog.e(TAG, "Re-encrypt: the document could not be encrypted (${e.message})")
            return Outcome.FAILED
        }
        return when (FirebaseUtil.replaceUserDoc(uid, Firebase.firestore, docFields) { it == revision }) {
            CloudSaveResult.WRITTEN -> Outcome.RE_ENCRYPTED
            CloudSaveResult.OFFLINE -> Outcome.FETCH_FAILED
            CloudSaveResult.NOT_LOADED_HERE -> {
                FileLog.w(TAG, "Re-encrypt: another device wrote the document in the meantime")
                Outcome.FAILED
            }
            CloudSaveResult.FAILED, CloudSaveResult.TOO_LARGE, CloudSaveResult.WIPED -> Outcome.FAILED
        }
    }

    /** What to tell the user about a document this device cannot read. */
    fun textOf(reason: CoreCipher.UnreadableReason): StringResource = when (reason) {
        CoreCipher.UnreadableReason.CIPHER_TOO_NEW -> Res.string.cloud_cipher_too_new
        CoreCipher.UnreadableReason.NOT_ENCRYPTED -> Res.string.cloud_not_encrypted
        CoreCipher.UnreadableReason.PASSWORD_MISSING -> Res.string.cloud_password_missing
        CoreCipher.UnreadableReason.PASSWORD_WRONG -> Res.string.cloud_password_wrong
        CoreCipher.UnreadableReason.KEY_UNAVAILABLE -> Res.string.cloud_key_unavailable
        CoreCipher.UnreadableReason.CIPHER_MALFORMED,
        CoreCipher.UnreadableReason.METADATA_MISSING,
        CoreCipher.UnreadableReason.DECRYPT_FAILED,
        CoreCipher.UnreadableReason.PAYLOAD_MALFORMED -> Res.string.cloud_cannot_decrypt
    }

    /** True when [doc] is a password document [password] decrypts. */
    private fun readableUnder(doc: Map<String, Any?>, password: String): Boolean =
        password.isNotEmpty() &&
            CoreCipher.resolveDocPayload(doc) { model, salt, iterations ->
                if (model == CoreCipher.KEY_MODEL_PASSWORD && salt != null && iterations != null) {
                    CoreCipher.derivePasswordKey(password, salt, iterations)
                } else {
                    null
                }
            } is CoreCipher.DocPayloadResult.Ready

    /** The one toast for the switch run's readable failure states. */
    private fun toastReEncryptFailure(detail: String, text: StringResource = Res.string.cloud_reencrypt_failed) {
        FileLog.e(TAG, "Re-encrypt: document left unchanged ($detail)")
        Toasts.show(App.instance, text, Toast.LENGTH_LONG)
    }

    /**
     * The user document (top level, byte fields as the SDK returns
     * them) or null when the fetch failed / timed out / the document
     * does not exist (the funnel lumps the last two together; both
     * mean "nothing to act on, retry later").
     */
    private suspend fun fetchUserDoc(uid: String): HashMap<String, Any>? = fetchUserDocResult(uid).getOrNull()

    /** success(null) = no document; failure = the fetch itself failed. */
    private suspend fun fetchUserDocResult(uid: String): Result<HashMap<String, Any>?> {
        val deferred = CompletableDeferred<Result<HashMap<String, Any>?>>()
        FirebaseUtil.getUserDataFromFirestore(uid, Firebase.firestore, Source.SERVER) { result ->
            deferred.complete(
                result.fold(
                    { Result.success(it) },
                    { if (it is NoSuchElementException) Result.success(null) else Result.failure(it) },
                )
            )
        }
        return try {
            withTimeout(FETCH_TIMEOUT_MS) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            FileLog.e(TAG, "Timed out fetching the user document")
            Result.failure(e)
        }
    }
}
