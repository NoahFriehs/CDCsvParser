package at.msd.friehs_bicha.cdcsvparser.util

import javax.crypto.SecretKey

/**
 * [SecretCipher] over AES-GCM ([CoreCipher]) with [key]; the default key is
 * the AndroidKeyStore key [alias] - created on first use, throws while the
 * Keystore is not available.
 */
class KeystoreSecretCipher(private val key: SecretKey) : SecretCipher {

    constructor(alias: String) : this(CoreCipher.keystoreKey(alias))

    override fun seal(plain: ByteArray): ByteArray = CoreCipher.encrypt(key, plain)

    override fun open(sealed: ByteArray): ByteArray = try {
        CoreCipher.decrypt(key, sealed)
    } catch (e: CoreCipher.CipherDecryptException) {
        throw UnreadableSecretException(e.message.orEmpty(), e)
    }
}
