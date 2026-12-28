package at.msd.friehs_bicha.cdcsvparser.util

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** [PasswordCipher] with the JDK's own cryptography. */
internal object JcePasswordCipher : PasswordCipher {
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    override fun randomBytes(count: Int): ByteArray = ByteArray(count).also { SecureRandom().nextBytes(it) }

    override fun seal(plain: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray {
        val iv = randomBytes(IV_BYTES)
        return iv + cipher(Cipher.ENCRYPT_MODE, password, salt, iterations, iv, header).doFinal(plain)
    }

    override fun open(sealed: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray? {
        if (sealed.size < IV_BYTES + TAG_BITS / 8) return null
        val cipher = cipher(Cipher.DECRYPT_MODE, password, salt, iterations, sealed.copyOf(IV_BYTES), header)
        return try {
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun cipher(mode: Int, password: String, salt: ByteArray, iterations: Int, iv: ByteArray, header: ByteArray): Cipher {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2withHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
            updateAAD(header)
        }
    }

    override fun compress(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    override fun decompress(bytes: ByteArray, limit: Int): ByteArray? = try {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (out.size() + read > limit) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    }
}
