package at.msd.friehs_bicha.cdcsvparser.util

/** What a file under a password needs from the platform: AES-256-GCM under a PBKDF2 key, and gzip. Slow on purpose: never on the main thread. */
interface PasswordCipher {
    fun randomBytes(count: Int): ByteArray

    /** IV, ciphertext and tag; [header] is not encrypted but checked with it. */
    fun seal(plain: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray

    /** null = another password, or the bytes or the [header] were changed. */
    fun open(sealed: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray?

    fun compress(bytes: ByteArray): ByteArray

    /** null = no compressed bytes, or more than [limit] bytes come out. */
    fun decompress(bytes: ByteArray, limit: Int): ByteArray?
}
