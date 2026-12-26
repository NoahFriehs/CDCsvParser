package at.msd.friehs_bicha.cdcsvparser.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.spec.KeySpec
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.Volatile

/**
 * Client-side encryption of the Firestore user document (AES-256-GCM).
 *
 * The financial payload (the wallet/transaction collections) leaves the
 * device only as ciphertext; every document records the metadata a decoder
 * needs: [FIELD_CIPHER_VERSION], [FIELD_KEY_MODEL] and - for the password
 * model - [FIELD_KDF_SALT]/[FIELD_KDF_ITERATIONS]. `appSettings` (incl. the
 * `dbVersion` compatibility marker) stays in the clear so the version gate
 * can run BEFORE any decrypt attempt.
 *
 * Key models:
 * - [KEY_MODEL_KEYSTORE]: a non-exportable AES-256 key generated once in
 *   the Android Keystore (see [getOrCreateKeystoreKey]); no key material
 *   ever leaves the device.
 * - [KEY_MODEL_PASSWORD]: an AES-256 key derived from the user's password
 *   via PBKDF2 (HMAC-SHA256, random 16-byte salt + [KDF_ITERATIONS], both
 *   stored in the document metadata), so only the password holder can
 *   decrypt.
 *
 * A document WITHOUT [FIELD_CIPHER_VERSION] is a legacy plaintext document:
 * the migration signal (this module only detects it, re-encrypting it is
 * the caller's job). A document WITH a HIGHER cipher version is "too new"
 * for this build and must be reported as such - never as "wrong key" - so
 * an old app reading a future document says the true thing.
 *
 * The Keystore access is the only platform-bound part; unit tests substitute a plain JCE AES key for the
 * device-bound key, which exercises the exact same encrypt/decrypt path.
 */
object CoreCipher : DeviceKeys {

    private const val TAG = "CoreCipher"

    // The document cipher format (bump-forward: a higher value = a format
    // this build cannot read; see DocCipherDecision.CiphertextTooNew).
    const val CIPHER_VERSION = 1

    /**
     * [CIPHER_VERSION] with the payload compressed before the encryption.
     * Written only when the plain one does not fit a document: a build from
     * before it cannot read it.
     */
    const val CIPHER_VERSION_GZIP = 2

    const val KEY_MODEL_KEYSTORE = ServicePrefs.KEY_MODEL_KEYSTORE
    const val KEY_MODEL_PASSWORD = ServicePrefs.KEY_MODEL_PASSWORD
    val KEY_MODELS = setOf(KEY_MODEL_KEYSTORE, KEY_MODEL_PASSWORD)

    // Document field names (top level, next to `appSettings`).
    const val FIELD_PAYLOAD = "payloadCipher"
    const val FIELD_CIPHER_VERSION = "cipherVersion"
    const val FIELD_KEY_MODEL = "keyModel"
    const val FIELD_KDF_SALT = "kdfSalt"
    const val FIELD_KDF_ITERATIONS = "kdfIterations"

    // The five payload collections - exactly the top-level keys the
    // firestore-shaped document carries (and the restore path reads).
    val PAYLOAD_COLLECTIONS =
        listOf("wallets", "outsideWallets", "transactions", "cardWallets", "cardTransactions")

    const val KDF_ALGORITHM = "PBKDF2withHmacSHA256"
    const val KDF_SALT_BYTES = 16
    /** For HMAC-SHA256 (each document names its own count, so older ones still open). */
    const val KDF_ITERATIONS = 600_000

    /** The most a document may ask for: the count is a running time, and whoever writes the document picks it. */
    const val MAX_KDF_ITERATIONS = 10_000_000

    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    private val GCM_TAG_BYTES = GCM_TAG_BITS / 8

    // The AndroidKeyStore alias for the device-bound key (fixed: a reset
    // of the device key material loses the documents, the documented
    // fallback is wipe + re-import).
    const val KEYSTORE_ALIAS = "at.msd.friehs_bicha.cdcsvparser.cloud.v1"

    /** The cipher failed to authenticate - tampered or foreign cipher. */
    class CipherDecryptException(message: String, cause: Throwable? = null) :
        Exception(message, cause)

    // ------------------------------------------------------------------
    // Document shape decision (pure)
    // ------------------------------------------------------------------

    sealed class DocCipherDecision {
        /** No cipher metadata: a legacy plaintext document (the migration signal). */
        data object PlaintextLegacy : DocCipherDecision()

        /** A cipher version this build implements: decrypt it. */
        data object CiphertextCurrent : DocCipherDecision()

        /** A later build's format: report "too new", never attempt a decrypt. */
        data class CiphertextTooNew(val version: Int) : DocCipherDecision()

        /** Cipher metadata present but malformed (wrong type / nonsense value). */
        data object CiphertextMalformed : DocCipherDecision()
    }

    /**
     * The version gate that runs NEXT TO (after) the existing `dbVersion`
     * string gate: absence of the metadata is the legacy/migrate signal,
     * a higher number must read as "too new" and not as "wrong key".
     */
    fun decideDocCipher(raw: Any?): DocCipherDecision = when (raw) {
        null -> DocCipherDecision.PlaintextLegacy
        is Number -> when (val version = raw.toInt()) {
            CIPHER_VERSION, CIPHER_VERSION_GZIP -> DocCipherDecision.CiphertextCurrent
            else -> if (version > CIPHER_VERSION_GZIP) {
                DocCipherDecision.CiphertextTooNew(version)
            } else {
                DocCipherDecision.CiphertextMalformed
            }
        }

        else -> DocCipherDecision.CiphertextMalformed
    }

    /**
     * The first-launch action a fetched user document requires (the pure
     * decision piece; PERFORMING it - the re-encrypt pass and the error
     * surfacing at the first-start check - is the caller's job):
     * - [NONE]: a current-version ciphertext, the normal restore path.
     * - [RE_ENCRYPT]: no cipher metadata - a legacy plaintext document;
     *   it can be re-written under the current key model without a
     *   decrypt (re-ENCRYPT only, the plaintext is already readable).
     * - [UNREADABLE]: "too new" or malformed cipher metadata - the
     *   document must be reported, never guessed.
     */
    enum class MigrationAction { NONE, RE_ENCRYPT, UNREADABLE }

    /** Pins the decision for a fetched document map (fake-doc safe). */
    fun migrationAction(doc: Map<String, Any?>): MigrationAction =
        when (decideDocCipher(doc[FIELD_CIPHER_VERSION])) {
            DocCipherDecision.PlaintextLegacy -> MigrationAction.RE_ENCRYPT
            DocCipherDecision.CiphertextCurrent -> MigrationAction.NONE
            is DocCipherDecision.CiphertextTooNew,
            DocCipherDecision.CiphertextMalformed -> MigrationAction.UNREADABLE
        }

    /**
     * The payload of a LEGACY plaintext document (no cipher metadata) for
     * the re-encrypt pass: the five collections exactly where the pre-
     * encryption document keeps them (top level), a missing collection
     * reading as EMPTY - old documents of the wallet-only era carry no
     * card half at all. Returns null when a collection that IS present
     * is not a list (a shape this app never wrote - the document is never
     * re-written over a guess).
     */
    fun legacyPayloadFromDoc(doc: Map<String, Any?>): Map<String, Any>? {
        val payload = HashMap<String, Any>()
        for (collection in PAYLOAD_COLLECTIONS) {
            val value = doc[collection]
            when {
                value == null -> payload[collection] = emptyList<Any>()
                value is List<*> -> payload[collection] = value
                else -> return null
            }
        }
        return payload
    }

    /**
     * The explicit no-decrypt error states. A restore may never fall back
     * to a partial load: every one of these is surfaced to the user
     * (wipe + re-import, or update the app) instead of an empty core.
     */
    enum class UnreadableReason {
        CIPHER_TOO_NEW,
        CIPHER_MALFORMED,
        /** A plaintext document on an account whose document was encrypted before: not written by this app. */
        NOT_ENCRYPTED,
        /** Cipher metadata missing/incomplete. */
        METADATA_MISSING,
        /** The device key cannot be used right now: the next try may work. */
        KEY_UNAVAILABLE,
        /** A password document, and this device holds no password. */
        PASSWORD_MISSING,
        /** A password document the stored password does not open. */
        PASSWORD_WRONG,
        /** GCM authentication failed: tampered or foreign ciphertext. */
        DECRYPT_FAILED,
        /** Decrypted bytes are not a well-formed payload document. */
        PAYLOAD_MALFORMED,
    }

    sealed class DocPayloadResult {
        /**
         * The readable document: the legacy plaintext as-is (the restore
         * path's existing map read) or the user map with the ciphertext
         * fields replaced by the decrypted payload collections.
         */
        class Ready(val payload: Map<String, Any>, val wasPlaintext: Boolean) : DocPayloadResult()

        class Unreadable(val reason: UnreadableReason) : DocPayloadResult()
    }

    /**
     * Reads the cipher layer of a fetched user document and yields the
     * document the restore path should parse.
     *
     * [keyResolver] maps the DOCUMENT'S key metadata to the local key (or
     * null when the device has none: no stored password, no usable
     * keystore); it is only invoked for a current-version
     * ciphertext, never for legacy/too-new documents.
     *
     * [encryptedBefore] = this device has seen the account's document
     * encrypted: a plaintext one is no legacy document then, but one that
     * somebody else put there.
     */
    fun resolveDocPayload(
        doc: Map<String, Any?>,
        encryptedBefore: Boolean = false,
        keyResolver: (keyModel: String, kdfSalt: ByteArray?, kdfIterations: Int?) -> SecretKey?,
    ): DocPayloadResult = when (val decision = decideDocCipher(doc[FIELD_CIPHER_VERSION])) {
        DocCipherDecision.PlaintextLegacy ->
            if (encryptedBefore) {
                DocPayloadResult.Unreadable(UnreadableReason.NOT_ENCRYPTED)
            } else {
                DocPayloadResult.Ready(java.util.HashMap(doc), wasPlaintext = true)
            }

        is DocCipherDecision.CiphertextTooNew ->
            DocPayloadResult.Unreadable(UnreadableReason.CIPHER_TOO_NEW)

        DocCipherDecision.CiphertextMalformed ->
            DocPayloadResult.Unreadable(UnreadableReason.CIPHER_MALFORMED)

        DocCipherDecision.CiphertextCurrent -> {
            val keyModel = doc[FIELD_KEY_MODEL] as? String
                ?: return DocPayloadResult.Unreadable(UnreadableReason.METADATA_MISSING)
            if (keyModel !in KEY_MODELS) {
                return DocPayloadResult.Unreadable(UnreadableReason.METADATA_MISSING)
            }
            val kdfSalt = if (keyModel == KEY_MODEL_PASSWORD) {
                bytesOrNull(doc[FIELD_KDF_SALT])
                    ?: return DocPayloadResult.Unreadable(UnreadableReason.METADATA_MISSING)
            } else {
                null
            }
            val kdfIterations = if (keyModel == KEY_MODEL_PASSWORD) {
                val count = (doc[FIELD_KDF_ITERATIONS] as? Number)?.toLong()
                    ?: return DocPayloadResult.Unreadable(UnreadableReason.METADATA_MISSING)
                // Checked as the Long it is stored as: cut to an Int a huge one can look small.
                if (count !in 1..MAX_KDF_ITERATIONS) return DocPayloadResult.Unreadable(UnreadableReason.CIPHER_MALFORMED)
                count.toInt()
            } else {
                null
            }
            // KDF metadata no write of this app produces: the KDF itself refuses it.
            if (kdfSalt != null && kdfSalt.isEmpty()) {
                return DocPayloadResult.Unreadable(UnreadableReason.CIPHER_MALFORMED)
            }
            val passwordModel = keyModel == KEY_MODEL_PASSWORD
            val key = try {
                keyResolver(keyModel, kdfSalt, kdfIterations)
            } catch (e: Exception) {
                FileLog.e(TAG, "No key for the document: ${e.javaClass.simpleName}")
                null
            } ?: return DocPayloadResult.Unreadable(
                if (passwordModel) UnreadableReason.PASSWORD_MISSING else UnreadableReason.KEY_UNAVAILABLE,
            )
            val blob = bytesOrNull(doc[FIELD_PAYLOAD])
                ?: return DocPayloadResult.Unreadable(UnreadableReason.METADATA_MISSING)
            val plain = try {
                decrypt(key, blob)
            } catch (e: CipherDecryptException) {
                // The cipher layer failed its authentication: the content
                // is unreadable (tampered, or produced by another key),
                // and NOTHING of it may leak into a partial load.
                return DocPayloadResult.Unreadable(
                    if (passwordModel) UnreadableReason.PASSWORD_WRONG else UnreadableReason.DECRYPT_FAILED,
                )
            } catch (e: Exception) {
                FileLog.e(TAG, "The key is not usable right now: ${e.javaClass.simpleName}")
                return DocPayloadResult.Unreadable(UnreadableReason.KEY_UNAVAILABLE)
            }
            val payload = try {
                val compressed = (doc[FIELD_CIPHER_VERSION] as Number).toInt() == CIPHER_VERSION_GZIP
                CloudPayloadCodec.decodePayload(if (compressed) CloudPayloadCodec.decompress(plain) else plain)
            } catch (e: CloudPayloadCodec.PayloadCodecException) {
                return DocPayloadResult.Unreadable(UnreadableReason.PAYLOAD_MALFORMED)
            }
            // The user map with the cipher fields replaced by the
            // decrypted collections - the restore path reads the same
            // top-level keys as from a legacy document.
            val merged = java.util.HashMap<String, Any>(doc)
            merged.remove(FIELD_PAYLOAD)
            merged.remove(FIELD_KEY_MODEL)
            merged.remove(FIELD_KDF_SALT)
            merged.remove(FIELD_KDF_ITERATIONS)
            merged.putAll(payload)
            DocPayloadResult.Ready(merged, wasPlaintext = false)
        }
    }

    // ------------------------------------------------------------------
    // Key derivation (pure JCE)
    // ------------------------------------------------------------------

    /** Derives the password-model AES-256 key (PBKDF2 / HMAC-SHA256). */
    fun derivePasswordKey(password: String, salt: ByteArray, iterations: Int): SecretKey {
        require(iterations >= 1) { "KDF iterations must be positive" }
        val spec: KeySpec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val derived = SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec)
        // The KDF hands the raw 256-bit material back under its own
        // "PBKDF2..." algorithm name, which a Cipher init refuses - re-wrap
        // it as the AES key it is.
        return SecretKeySpec(derived.encoded, "AES")
    }

    /** A fresh random KDF salt (stored in the document metadata per write). */
    fun randomKdfSalt(): ByteArray = ByteArray(KDF_SALT_BYTES).also { SecureRandom().nextBytes(it) }

    // ------------------------------------------------------------------
    // AES-256-GCM (pure JCE)
    // ------------------------------------------------------------------

    /**
     * Encrypts with a fresh random 12-byte IV per write. Output layout:
     * IV (12 bytes) || ciphertext || GCM tag (16 bytes).
     */
    fun encrypt(key: SecretKey, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // The cipher draws the IV: an AndroidKeyStore key refuses a
        // caller-provided one ("Caller-provided IV not permitted").
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        check(iv != null && iv.size == GCM_IV_BYTES) { "unexpected GCM IV length ${iv?.size}" }
        return iv + cipher.doFinal(plaintext)
    }

    /**
     * Reverses [encrypt]. A tampered or foreign ciphertext fails GCM
     * authentication and surfaces as [CipherDecryptException] (never a
     * partial / silent result), like a key that is gone for good. A Keystore
     * that is busy or not answering throws its own exception: the same
     * ciphertext may open on the next try.
     */
    fun decrypt(key: SecretKey, blob: ByteArray): ByteArray {
        if (blob.size <= GCM_IV_BYTES + GCM_TAG_BYTES) {
            throw CipherDecryptException("ciphertext shorter than IV + tag")
        }
        val iv = blob.copyOfRange(0, GCM_IV_BYTES)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(blob.copyOfRange(GCM_IV_BYTES, blob.size))
        } catch (e: AEADBadTagException) {
            throw CipherDecryptException("GCM authentication failed", e)
        } catch (e: InvalidKeyException) {
            // The Keystore wraps its own failures of the moment in this type,
            // with a cause; a plain refusal (wrong size) has none.
            if (e is KeyPermanentlyInvalidatedException || e.cause == null) {
                throw CipherDecryptException("the key was refused", e)
            }
            throw e
        }
    }

    // ------------------------------------------------------------------
    // Document field assembly (pure)
    // ------------------------------------------------------------------

    /**
     * The cipher fields of a new user document for the given [payload]
     * (the five collections). The password model stores a FRESH random
     * salt per write; the keystore model stores none (the key is
     * device-bound and the document is self-describing).
     *
     * @throws CloudPayloadCodec.PayloadTooLargeException when it does not fit
     * one document, not even compressed.
     */
    fun buildEncryptedDocFields(
        payload: Map<String, Any?>,
        key: SecretKey,
        keyModel: String,
        kdfSalt: ByteArray? = null,
        kdfIterations: Int? = null,
    ): HashMap<String, Any> {
        require(keyModel in KEY_MODELS) { "unknown key model: $keyModel" }
        require((keyModel == KEY_MODEL_PASSWORD) == (kdfSalt != null && kdfIterations != null)) {
            "password model and KDF metadata must both be present or both absent"
        }
        val fields = HashMap<String, Any>()
        val plain = CloudPayloadCodec.encodePayload(payload)
        val fits = plain.size <= CloudPayloadCodec.LIMIT_BYTES
        val content = if (fits) plain else CloudPayloadCodec.compress(plain)
        if (content.size > CloudPayloadCodec.LIMIT_BYTES) {
            throw CloudPayloadCodec.PayloadTooLargeException("payload of ${plain.size} bytes, ${content.size} compressed")
        }
        fields[FIELD_PAYLOAD] = encrypt(key, content)
        fields[FIELD_CIPHER_VERSION] = if (fits) CIPHER_VERSION else CIPHER_VERSION_GZIP
        fields[FIELD_KEY_MODEL] = keyModel
        if (kdfSalt != null) {
            fields[FIELD_KDF_SALT] = kdfSalt
            fields[FIELD_KDF_ITERATIONS] = requireNotNull(kdfIterations) { "a KDF salt needs its iteration count" }
        }
        return fields
    }

    // ------------------------------------------------------------------
    // The device-bound key (Android-only; never exercised in JVM tests)
    // ------------------------------------------------------------------

    @Volatile
    private var keystoreKey: SecretKey? = null

    /**
     * The non-exportable AndroidKeyStore AES-256/GCM key at [alias],
     * generated on first use (the material never leaves the secure
     * hardware). Throws where there is no AndroidKeyStore (JVM tests).
     */
    fun keystoreKey(alias: String): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
                SecureRandom(),
            )
        }.generateKey()
    }

    /**
     * The non-exportable AndroidKeyStore AES-256 key (generated once at
     * the fixed alias [KEYSTORE_ALIAS]). Returns null when the platform
     * refuses (e.g. a JVM unit test) - the caller treats that as
     * "no key right now" (the KEY_UNAVAILABLE error state).
     */
    override fun getOrCreateKeystoreKey(): SecretKey? = deviceKey { keystoreKey(KEYSTORE_ALIAS) }

    /**
     * The device key for READING a document: null when this device never
     * made one or lost it. Creating one here would fail later as "damaged
     * document" instead of naming the missing key.
     */
    override fun existingKeystoreKey(): SecretKey? = deviceKey {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    }

    private fun deviceKey(read: () -> SecretKey?): SecretKey? {
        keystoreKey?.let { return it }
        val key = try {
            read() ?: return null
        } catch (e: Exception) {
            FileLog.e(TAG, "Keystore key unavailable: ${e.message}")
            return null
        }
        keystoreKey = key
        return key
    }

    // ------------------------------------------------------------------

    /** Accepts the byte-ish representations Firestore may hand back. */
    internal fun bytesOrNull(value: Any?): ByteArray? = when (value) {
        null -> null
        is ByteArray -> value
        is List<*> -> if (value.all { it is Number }) {
            value.map { (it as Number).toByte() }.toByteArray()
        } else {
            null
        }

        is java.nio.ByteBuffer -> {
            val bytes = ByteArray(value.remaining())
            value.duplicate().get(bytes)
            bytes
        }

        else -> null
    }
}
