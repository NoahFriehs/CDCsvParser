package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Security.SecItemCopyMatching
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateDecryptedData
import platform.Security.SecKeyCreateEncryptedData
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyRef
import platform.Security.errSecInteractionNotAllowed
import platform.Security.errSecItemNotFound
import platform.Security.errSecNotAvailable
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmECIESEncryptionCofactorX963SHA256AESGCM
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnRef

/**
 * [SecretCipher] with an elliptic-curve key pair: ECIES seals under AES-GCM
 * with a key only [key] can derive again. The key lives in the Keychain
 * bound to this device ([keychainKey]), so a backup's secrets file does not
 * open elsewhere. No access group is named: a sideloaded app is signed again
 * under another team, where a fixed group would lock it out.
 */
@OptIn(ExperimentalForeignApi::class)
class KeychainSecretCipher(private val key: SecKeyRef) : SecretCipher {

    override fun seal(plain: ByteArray): ByteArray {
        val public = SecKeyCopyPublicKey(key) ?: throw IllegalStateException("No public key")
        try {
            return transform(plain) { data, error ->
                SecKeyCreateEncryptedData(public, kSecKeyAlgorithmECIESEncryptionCofactorX963SHA256AESGCM, data, error)
            }
        } finally {
            CFRelease(public)
        }
    }

    override fun open(sealed: ByteArray): ByteArray = try {
        transform(sealed) { data, error ->
            SecKeyCreateDecryptedData(key, kSecKeyAlgorithmECIESEncryptionCofactorX963SHA256AESGCM, data, error)
        }
    } catch (e: SecurityFailure) {
        // A locked or unavailable Keychain says nothing about the file.
        if (e.code in NOT_NOW) throw e
        throw UnreadableSecretException(e.message.orEmpty(), e)
    }

    private fun transform(
        input: ByteArray,
        run: (CFDataRef?, kotlinx.cinterop.CPointer<CFErrorRefVar>) -> CFDataRef?,
    ): ByteArray = memScoped {
        val error = alloc<CFErrorRefVar>()
        @Suppress("UNCHECKED_CAST")
        val data = CFBridgingRetain(input.toNSData()) as CFDataRef?
        try {
            val result = run(data, error.ptr) ?: throw failure(error)
            (CFBridgingRelease(result) as NSData).toByteArray()
        } finally {
            CFRelease(data)
        }
    }

    companion object {

        private var found: SecKeyRef? = null

        /** The device's key [alias], created on first use; throws while the Keychain is not available. */
        fun keychainKey(alias: String): SecKeyRef = found ?: (stored(alias) ?: create(alias)).also { found = it }

        /** A key that is kept nowhere (tests). */
        internal fun ephemeralKey(): SecKeyRef = create(null)

        private fun stored(alias: String): SecKeyRef? = memScoped {
            val result = alloc<CFTypeRefVar>()
            val status = withDictionary(
                kSecClass to kSecClassKey,
                kSecAttrKeyType to kSecAttrKeyTypeECSECPrimeRandom,
                kSecAttrApplicationTag to tag(alias),
                kSecReturnRef to true,
            ) { SecItemCopyMatching(it, result.ptr) }
            when (status) {
                errSecSuccess -> {
                    @Suppress("UNCHECKED_CAST")
                    result.value as SecKeyRef?
                }
                errSecItemNotFound -> null
                // A locked device, not a missing key: a new one would orphan the file.
                else -> throw IllegalStateException("Keychain: $status")
            }
        }

        private fun create(alias: String?): SecKeyRef = memScoped {
            val error = alloc<CFErrorRefVar>()
            val attributes: List<Pair<CFStringRef?, Any?>> = if (alias == null) {
                listOf(kSecAttrIsPermanent to false)
            } else {
                listOf(
                    kSecAttrIsPermanent to true,
                    kSecAttrApplicationTag to tag(alias),
                    kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                )
            }
            withDictionary(*attributes.toTypedArray()) { private ->
                withDictionary(
                    kSecAttrKeyType to kSecAttrKeyTypeECSECPrimeRandom,
                    kSecAttrKeySizeInBits to 256,
                    kSecPrivateKeyAttrs to private,
                ) { SecKeyCreateRandomKey(it, error.ptr) }
            } ?: throw failure(error)
        }

        private fun tag(alias: String): NSData = alias.encodeToByteArray().toNSData()

        private val NOT_NOW = setOf(errSecInteractionNotAllowed.toLong(), errSecNotAvailable.toLong())

        private class SecurityFailure(val code: Long?, text: String?) : IllegalStateException("Security: $code $text")

        private fun failure(error: CFErrorRefVar): SecurityFailure {
            val cause = error.value?.let { CFBridgingRelease(it) as? NSError }
            return SecurityFailure(cause?.code, cause?.localizedDescription)
        }

        /** [block] over a CF dictionary: CF values go in as they are, Kotlin and NS ones bridged. */
        private fun <T> withDictionary(vararg entries: Pair<CFStringRef?, Any?>, block: (CFDictionaryRef?) -> T): T {
            val dictionary = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
            try {
                for ((name, value) in entries) {
                    @Suppress("UNCHECKED_CAST")
                    when (value) {
                        true -> CFDictionarySetValue(dictionary, name, kCFBooleanTrue)
                        false -> CFDictionarySetValue(dictionary, name, platform.CoreFoundation.kCFBooleanFalse)
                        is Int -> bridged(NSNumber(int = value)) { CFDictionarySetValue(dictionary, name, it) }
                        is NSData -> bridged(value) { CFDictionarySetValue(dictionary, name, it) }
                        else -> CFDictionarySetValue(dictionary, name, value as CFTypeRef?)
                    }
                }
                return block(dictionary)
            } finally {
                CFRelease(dictionary)
            }
        }

        /** The dictionary keeps its own reference; ours goes back at once. */
        private fun bridged(value: Any, use: (CFTypeRef?) -> Unit) {
            val ref = CFBridgingRetain(value)
            use(ref)
            CFRelease(ref)
        }
    }
}
