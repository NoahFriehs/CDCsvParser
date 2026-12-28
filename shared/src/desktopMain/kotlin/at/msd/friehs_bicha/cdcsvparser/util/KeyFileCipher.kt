package at.msd.friehs_bicha.cdcsvparser.util

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * [SecretCipher] under a random key in [keyFile], readable by the user only.
 * It keeps the API keys off other accounts and out of the settings file; both
 * files are in the data folder, so a copy of that folder holds the keys, and a
 * program that runs as the user can read them, as it can the save.
 */
class KeyFileCipher(private val keyFile: File) : SecretCipher {

    override fun seal(plain: ByteArray): ByteArray {
        val iv = ByteArray(IV).also { SecureRandom().nextBytes(it) }
        return iv + cipher(Cipher.ENCRYPT_MODE, key() ?: firstKey(), iv).doFinal(plain)
    }

    override fun open(sealed: ByteArray): ByteArray {
        val key = key() ?: throw UnreadableSecretException("no key file")
        if (sealed.size <= IV) throw UnreadableSecretException("too short")
        return try {
            cipher(Cipher.DECRYPT_MODE, key, sealed.copyOf(IV)).doFinal(sealed, IV, sealed.size - IV)
        } catch (e: GeneralSecurityException) {
            throw UnreadableSecretException("another key", e)
        }
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

    // An unreadable file throws: "not now", never "make a new one".
    private fun key(): ByteArray? = if (keyFile.exists()) keyFile.readBytes().takeIf { it.size == KEY } else null

    /** Two stores share the file, each with a cipher of its own: the first of them makes the key. */
    private fun firstKey(): ByteArray = synchronized(FIRST_KEY) { key() ?: create() }

    private fun create(): ByteArray {
        val key = ByteArray(KEY).also { SecureRandom().nextBytes(it) }
        val temp = File(keyFile.path + TEMP_SUFFIX)
        temp.delete()
        temp.createNewFile()
        ownerOnly(temp)
        temp.writeBytes(key)
        Files.move(temp.toPath(), keyFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        return key
    }

    companion object {
        private val FIRST_KEY = Any()
        private const val IV = 12
        private const val KEY = 32

        /** Takes every right but the user's; where the file system knows no such rights, the folder's have to do. */
        fun ownerOnly(file: File) {
            val rights = setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE) +
                if (file.isDirectory) setOf(PosixFilePermission.OWNER_EXECUTE) else emptySet()
            runCatching { Files.setPosixFilePermissions(file.toPath(), rights) }
        }
    }
}
