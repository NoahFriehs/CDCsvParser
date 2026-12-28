package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CCKeyDerivationPBKDF
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCPBKDF2
import platform.CoreCrypto.kCCPRFHmacAlgSHA256
import platform.CoreCrypto.kCCSuccess
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar
import platform.zlib.MAX_WBITS
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

/**
 * [PasswordCipher] with CommonCrypto (the key, AES) and zlib. CommonCrypto has
 * no public GCM and CryptoKit is Swift only: [AesGcm] adds that part.
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosPasswordCipher : PasswordCipher {
    private const val IV_BYTES = 12
    private const val KEY_BYTES = 32

    /** zlib's window bits plus this = with gzip's header and check. */
    private const val GZIP = 16
    private const val CHUNK = 64 * 1024

    override fun randomBytes(count: Int): ByteArray = ByteArray(count).also { bytes ->
        if (count == 0) return@also
        val status = bytes.usePinned { SecRandomCopyBytes(kSecRandomDefault, count.convert(), it.addressOf(0)) }
        check(status == errSecSuccess) { "No random bytes: $status" }
    }

    override fun seal(plain: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray {
        val iv = randomBytes(IV_BYTES)
        return iv + gcm(password, salt, iterations).seal(plain, iv, header)
    }

    override fun open(sealed: ByteArray, password: String, salt: ByteArray, iterations: Int, header: ByteArray): ByteArray? {
        if (sealed.size < IV_BYTES) return null
        return gcm(password, salt, iterations).open(sealed.copyOfRange(IV_BYTES, sealed.size), sealed.copyOf(IV_BYTES), header)
    }

    private fun gcm(password: String, salt: ByteArray, iterations: Int): AesGcm {
        val key = derive(password, salt, iterations)
        return AesGcm { encryptBlocks(key, it) }
    }

    private fun derive(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val key = ByteArray(KEY_BYTES)
        val status = key.asUByteArray().usePinned { out ->
            salt.asUByteArray().usePinned { salted ->
                CCKeyDerivationPBKDF(
                    kCCPBKDF2, password, password.encodeToByteArray().size.convert(), salted.addressOf(0), salt.size.convert(),
                    kCCPRFHmacAlgSHA256, iterations.convert(), out.addressOf(0), KEY_BYTES.convert(),
                )
            }
        }
        check(status == kCCSuccess) { "No key: $status" }
        return key
    }

    private fun encryptBlocks(key: ByteArray, blocks: ByteArray): ByteArray = memScoped {
        val out = ByteArray(blocks.size)
        val moved = alloc<size_tVar>()
        val status = key.usePinned { k ->
            blocks.usePinned { input ->
                out.usePinned { output ->
                    CCCrypt(
                        kCCEncrypt, kCCAlgorithmAES, kCCOptionECBMode, k.addressOf(0), KEY_BYTES.convert(), null,
                        input.addressOf(0), blocks.size.convert(), output.addressOf(0), out.size.convert(), moved.ptr,
                    )
                }
            }
        }
        check(status == kCCSuccess && moved.value.toLong() == blocks.size.toLong()) { "AES: $status" }
        out
    }

    override fun compress(bytes: ByteArray): ByteArray = memScoped {
        val stream = alloc<z_stream>()
        check(deflateInit2(stream.ptr, Z_DEFAULT_COMPRESSION, Z_DEFLATED, MAX_WBITS + GZIP, 8, Z_DEFAULT_STRATEGY) == Z_OK) { "No compression" }
        try {
            checkNotNull(run(stream, bytes, Int.MAX_VALUE, Z_FINISH) { deflate(stream.ptr, it) }) { "Compressing failed" }
        } finally {
            deflateEnd(stream.ptr)
        }
    }

    override fun decompress(bytes: ByteArray, limit: Int): ByteArray? = memScoped {
        val stream = alloc<z_stream>()
        if (inflateInit2(stream.ptr, MAX_WBITS + GZIP) != Z_OK) return null
        try {
            run(stream, bytes, limit, Z_NO_FLUSH) { inflate(stream.ptr, it) }
        } finally {
            inflateEnd(stream.ptr)
        }
    }

    /** All that [step] makes of [bytes]; null = not to the end, or more than [limit] bytes. */
    private fun run(stream: z_stream, bytes: ByteArray, limit: Int, flush: Int, step: (Int) -> Int): ByteArray? {
        if (bytes.isEmpty() && flush != Z_FINISH) return null
        val parts = ArrayList<ByteArray>()
        var size = 0L
        // An empty array has no address to pin.
        val input = if (bytes.isEmpty()) ByteArray(1) else bytes
        val chunk = ByteArray(CHUNK)
        input.usePinned { from ->
            stream.next_in = from.addressOf(0).reinterpret()
            stream.avail_in = bytes.size.convert()
            while (true) {
                val status = chunk.usePinned { to ->
                    stream.next_out = to.addressOf(0).reinterpret()
                    stream.avail_out = CHUNK.convert()
                    step(flush)
                }
                val made = CHUNK - stream.avail_out.toInt()
                size += made
                if (size > limit) return null
                if (made > 0) parts += chunk.copyOf(made)
                if (status == Z_STREAM_END) break
                // Neither done nor any progress: the input is cut or no compressed bytes.
                if (status != Z_OK || made == 0) return null
            }
        }
        val out = ByteArray(size.toInt())
        var at = 0
        parts.forEach { it.copyInto(out, at); at += it.size }
        return out
    }
}
