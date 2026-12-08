package at.msd.friehs_bicha.cdcsvparser.sync

import java.math.BigInteger
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Watch-only address derivation on the device (pure, JVM-tested against the
 * BIP32 / BIP84 vectors and the CashAddr spec): an account's extended
 * public key (xpub / ypub / zpub) yields its receive and change addresses,
 * so no explorer ever sees the extended key itself. Public derivation only -
 * no private key is ever handled.
 */
object ChainKeys {

    // ---- secp256k1 ------------------------------------------------------------

    private val P = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16)
    private val N = BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16)
    private val G = Point(
        BigInteger("79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798", 16),
        BigInteger("483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8", 16),
    )
    private val SEVEN = BigInteger.valueOf(7)
    private val TWO = BigInteger.valueOf(2)

    private data class Point(val x: BigInteger, val y: BigInteger)

    private fun add(a: Point?, b: Point?): Point? {
        if (a == null) return b
        if (b == null) return a
        if (a.x == b.x) {
            if (a.y != b.y || a.y.signum() == 0) return null
            return double(a)
        }
        val l = b.y.subtract(a.y).multiply(b.x.subtract(a.x).modInverse(P)).mod(P)
        val x = l.multiply(l).subtract(a.x).subtract(b.x).mod(P)
        return Point(x, l.multiply(a.x.subtract(x)).subtract(a.y).mod(P))
    }

    private fun double(a: Point): Point {
        val l = BigInteger.valueOf(3).multiply(a.x).multiply(a.x).multiply(TWO.multiply(a.y).modInverse(P)).mod(P)
        val x = l.multiply(l).subtract(a.x.shiftLeft(1)).mod(P)
        return Point(x, l.multiply(a.x.subtract(x)).subtract(a.y).mod(P))
    }

    private fun multiply(k: BigInteger, p: Point): Point? {
        var result: Point? = null
        var addend: Point? = p
        for (i in 0 until k.bitLength()) {
            if (k.testBit(i)) result = add(result, addend)
            addend = addend?.let(::double)
        }
        return result
    }

    private fun decompress(bytes: ByteArray): Point {
        require(bytes.size == 33 && (bytes[0].toInt() == 2 || bytes[0].toInt() == 3)) { "not a compressed key" }
        val x = BigInteger(1, bytes.copyOfRange(1, 33))
        val ySq = x.modPow(BigInteger.valueOf(3), P).add(SEVEN).mod(P)
        var y = ySq.modPow(P.add(BigInteger.ONE).shiftRight(2), P)
        require(y.modPow(TWO, P) == ySq) { "not on the curve" }
        if (y.testBit(0) != (bytes[0].toInt() == 3)) y = P.subtract(y)
        return Point(x, y)
    }

    private fun compress(p: Point): ByteArray {
        val x = p.x.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else ByteArray(32 - it.size) + it }
        return byteArrayOf(if (p.y.testBit(0)) 3 else 2) + x
    }

    // ---- extended keys ----------------------------------------------------------

    /** How an account's addresses are encoded. */
    enum class Script { P2PKH, P2SH_P2WPKH, P2WPKH, CASHADDR }

    data class ExtendedKey(val depth: Int, val chainCode: ByteArray, val publicKey: ByteArray, val script: Script) {
        override fun equals(other: Any?) =
            other is ExtendedKey && depth == other.depth && chainCode.contentEquals(other.chainCode) &&
                publicKey.contentEquals(other.publicKey) && script == other.script
        override fun hashCode() = publicKey.contentHashCode()
    }

    /** Parses an xpub / ypub / zpub; [cashAddr] = a Bitcoin Cash account (xpub, coin type 145). */
    fun parseExtended(text: String, cashAddr: Boolean = false): ExtendedKey {
        val data = Base58.decodeChecked(text.trim())
        require(data.size == 78) { "not an extended key" }
        val version = ((data[0].toInt() and 0xff) shl 24) or ((data[1].toInt() and 0xff) shl 16) or
            ((data[2].toInt() and 0xff) shl 8) or (data[3].toInt() and 0xff)
        val script = when (version) {
            0x0488B21E -> if (cashAddr) Script.CASHADDR else Script.P2PKH
            0x049D7CB2 -> Script.P2SH_P2WPKH
            0x04B24746 -> Script.P2WPKH
            else -> throw IllegalArgumentException("only xpub, ypub or zpub")
        }
        require(!(cashAddr && script != Script.CASHADDR)) { "Bitcoin Cash takes an xpub" }
        val key = data.copyOfRange(45, 78)
        decompress(key)
        return ExtendedKey(data[4].toInt() and 0xff, data.copyOfRange(13, 45), key, script)
    }

    /** The public child [index] (non-hardened, CKDpub). */
    fun child(parent: ExtendedKey, index: Int): ExtendedKey {
        require(index >= 0) { "hardened children need the private key" }
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(parent.chainCode, "HmacSHA512"))
        mac.update(parent.publicKey)
        mac.update(byteArrayOf((index ushr 24).toByte(), (index ushr 16).toByte(), (index ushr 8).toByte(), index.toByte()))
        val i = mac.doFinal()
        val il = BigInteger(1, i.copyOfRange(0, 32))
        require(il < N) { "invalid child" }
        val point = add(multiply(il, G), decompress(parent.publicKey)) ?: throw IllegalArgumentException("invalid child")
        return ExtendedKey(parent.depth + 1, i.copyOfRange(32, 64), compress(point), parent.script)
    }

    /** The address of the account's [chain] (0 receive, 1 change) at [index]. */
    fun address(account: ExtendedKey, chain: Int, index: Int): String = addressOf(child(child(account, chain), index))

    fun addressOf(key: ExtendedKey): String {
        val h = hash160(key.publicKey)
        return when (key.script) {
            Script.P2PKH -> Base58.encodeChecked(byteArrayOf(0x00) + h)
            Script.P2SH_P2WPKH -> Base58.encodeChecked(byteArrayOf(0x05) + hash160(byteArrayOf(0x00, 0x14) + h))
            Script.P2WPKH -> Bech32.segwit("bc", 0, h)
            Script.CASHADDR -> CashAddr.p2pkh(h)
        }
    }

    /** A legacy P2PKH address in CashAddr form (Bitcoin Cash explorers list cashaddr). */
    fun legacyToCashAddr(address: String): String {
        val data = Base58.decodeChecked(address)
        require(data.size == 21 && data[0].toInt() == 0) { "not a P2PKH address" }
        return CashAddr.p2pkh(data.copyOfRange(1, 21))
    }

    fun hash160(data: ByteArray): ByteArray = Ripemd160.digest(MessageDigest.getInstance("SHA-256").digest(data))

    // ---- encodings ---------------------------------------------------------------

    object Base58 {
        private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
        private val B58 = BigInteger.valueOf(58)

        fun encodeChecked(payload: ByteArray): String {
            val data = payload + sha256d(payload).copyOfRange(0, 4)
            var n = BigInteger(1, data)
            val sb = StringBuilder()
            while (n.signum() > 0) {
                val (q, r) = n.divideAndRemainder(B58)
                sb.append(ALPHABET[r.toInt()])
                n = q
            }
            for (b in data) if (b.toInt() == 0) sb.append('1') else break
            return sb.reverse().toString()
        }

        fun decodeChecked(text: String): ByteArray {
            var n = BigInteger.ZERO
            for (c in text) {
                val v = ALPHABET.indexOf(c)
                require(v >= 0) { "not base58" }
                n = n.multiply(B58).add(BigInteger.valueOf(v.toLong()))
            }
            val body = n.toByteArray().let { if (it.size > 1 && it[0].toInt() == 0) it.copyOfRange(1, it.size) else it }
            val zeros = text.takeWhile { it == '1' }.length
            val data = ByteArray(zeros) + if (n.signum() == 0) ByteArray(0) else body
            require(data.size > 4) { "too short" }
            val payload = data.copyOfRange(0, data.size - 4)
            require(sha256d(payload).copyOfRange(0, 4).contentEquals(data.copyOfRange(data.size - 4, data.size))) { "bad checksum" }
            return payload
        }

        private fun sha256d(b: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").let { it.digest(it.digest(b)) }
    }

    internal const val CHARSET = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"

    /** 8-bit to 5-bit groups (padded). */
    internal fun toFive(data: ByteArray): IntArray {
        val out = ArrayList<Int>()
        var acc = 0
        var bits = 0
        for (b in data) {
            acc = (acc shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out += (acc shr bits) and 31
            }
        }
        if (bits > 0) out += (acc shl (5 - bits)) and 31
        return out.toIntArray()
    }

    object Bech32 {
        private val GEN = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)

        private fun polymod(values: IntArray): Int {
            var chk = 1
            for (v in values) {
                val top = chk ushr 25
                chk = ((chk and 0x1ffffff) shl 5) xor v
                for (i in 0 until 5) if ((top shr i) and 1 == 1) chk = chk xor GEN[i]
            }
            return chk
        }

        fun segwit(hrp: String, version: Int, program: ByteArray): String {
            val data = intArrayOf(version) + toFive(program)
            val expanded = hrp.map { it.code shr 5 } + 0 + hrp.map { it.code and 31 }
            val mod = polymod((expanded + data.toList() + List(6) { 0 }).toIntArray()) xor 1
            val checksum = IntArray(6) { (mod shr (5 * (5 - it))) and 31 }
            return hrp + "1" + (data + checksum).joinToString("") { CHARSET[it].toString() }
        }
    }

    object CashAddr {
        private val GEN = longArrayOf(0x98f2bc8e61L, 0x79b76d99e2L, 0xf33e5fb3c4L, 0xae2eabe2a8L, 0x1e4f43e470L)

        private fun polymod(values: IntArray): Long {
            var c = 1L
            for (d in values) {
                val c0 = c ushr 35
                c = ((c and 0x07ffffffffL) shl 5) xor d.toLong()
                for (i in 0 until 5) if ((c0 shr i) and 1L == 1L) c = c xor GEN[i]
            }
            return c xor 1L
        }

        /** The P2PKH CashAddr of a 20-byte hash, without the "bitcoincash:" prefix. */
        fun p2pkh(hash: ByteArray): String {
            val payload = toFive(byteArrayOf(0) + hash)
            val prefix = "bitcoincash".map { it.code and 31 }
            val mod = polymod((prefix + 0 + payload.toList() + List(8) { 0 }).toIntArray())
            val checksum = IntArray(8) { ((mod shr (5 * (7 - it))) and 31).toInt() }
            return (payload + checksum).joinToString("") { CHARSET[it].toString() }
        }
    }

    /** RIPEMD-160 (not in the Android crypto providers). */
    object Ripemd160 {
        private val R = intArrayOf(
            0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 7, 4, 13, 1, 10, 6, 15, 3, 12, 0, 9, 5, 2, 14, 11, 8,
            3, 10, 14, 4, 9, 15, 8, 1, 2, 7, 0, 6, 13, 11, 5, 12, 1, 9, 11, 10, 0, 8, 12, 4, 13, 3, 7, 15, 14, 5, 6, 2,
            4, 0, 5, 9, 7, 12, 2, 10, 14, 1, 3, 8, 11, 6, 15, 13,
        )
        private val RP = intArrayOf(
            5, 14, 7, 0, 9, 2, 11, 4, 13, 6, 15, 8, 1, 10, 3, 12, 6, 11, 3, 7, 0, 13, 5, 10, 14, 15, 8, 12, 4, 9, 1, 2,
            15, 5, 1, 3, 7, 14, 6, 9, 11, 8, 12, 2, 10, 0, 4, 13, 8, 6, 4, 1, 3, 11, 15, 0, 5, 12, 2, 13, 9, 7, 10, 14,
            12, 15, 10, 4, 1, 5, 8, 7, 6, 2, 13, 14, 0, 3, 9, 11,
        )
        private val S = intArrayOf(
            11, 14, 15, 12, 5, 8, 7, 9, 11, 13, 14, 15, 6, 7, 9, 8, 7, 6, 8, 13, 11, 9, 7, 15, 7, 12, 15, 9, 11, 7, 13, 12,
            11, 13, 6, 7, 14, 9, 13, 15, 14, 8, 13, 6, 5, 12, 7, 5, 11, 12, 14, 15, 14, 15, 9, 8, 9, 14, 5, 6, 8, 6, 5, 12,
            9, 15, 5, 11, 6, 8, 13, 12, 5, 12, 13, 14, 11, 8, 5, 6,
        )
        private val SP = intArrayOf(
            8, 9, 9, 11, 13, 15, 15, 5, 7, 7, 8, 11, 14, 14, 12, 6, 9, 13, 15, 7, 12, 8, 9, 11, 7, 7, 12, 7, 6, 15, 13, 11,
            9, 7, 15, 11, 8, 6, 6, 14, 12, 13, 5, 14, 13, 13, 7, 5, 15, 5, 8, 11, 14, 14, 6, 14, 6, 9, 12, 9, 12, 5, 15, 8,
            8, 5, 12, 9, 12, 5, 14, 6, 8, 13, 6, 5, 15, 13, 11, 11,
        )
        private val K = intArrayOf(0x00000000, 0x5A827999, 0x6ED9EBA1, 0x8F1BBCDC.toInt(), 0xA953FD4E.toInt())
        private val KP = intArrayOf(0x50A28BE6, 0x5C4DD124, 0x6D703EF3, 0x7A6D76E9, 0x00000000)

        private fun f(j: Int, x: Int, y: Int, z: Int): Int = when (j / 16) {
            0 -> x xor y xor z
            1 -> (x and y) or (x.inv() and z)
            2 -> (x or y.inv()) xor z
            3 -> (x and z) or (y and z.inv())
            else -> x xor (y or z.inv())
        }

        fun digest(message: ByteArray): ByteArray {
            val padded = run {
                val len = message.size
                val total = ((len + 8) / 64 + 1) * 64
                val out = message.copyOf(total)
                out[len] = 0x80.toByte()
                val bits = len.toLong() * 8
                for (i in 0 until 8) out[total - 8 + i] = (bits ushr (8 * i)).toByte()
                out
            }
            var h0 = 0x67452301
            var h1 = 0xEFCDAB89.toInt()
            var h2 = 0x98BADCFE.toInt()
            var h3 = 0x10325476
            var h4 = 0xC3D2E1F0.toInt()
            val x = IntArray(16)
            for (block in 0 until padded.size / 64) {
                for (i in 0 until 16) {
                    val o = block * 64 + i * 4
                    x[i] = (padded[o].toInt() and 0xff) or ((padded[o + 1].toInt() and 0xff) shl 8) or
                        ((padded[o + 2].toInt() and 0xff) shl 16) or ((padded[o + 3].toInt() and 0xff) shl 24)
                }
                var a = h0; var b = h1; var c = h2; var d = h3; var e = h4
                var ap = h0; var bp = h1; var cp = h2; var dp = h3; var ep = h4
                for (j in 0 until 80) {
                    var t = Integer.rotateLeft(a + f(j, b, c, d) + x[R[j]] + K[j / 16], S[j]) + e
                    a = e; e = d; d = Integer.rotateLeft(c, 10); c = b; b = t
                    t = Integer.rotateLeft(ap + f(79 - j, bp, cp, dp) + x[RP[j]] + KP[j / 16], SP[j]) + ep
                    ap = ep; ep = dp; dp = Integer.rotateLeft(cp, 10); cp = bp; bp = t
                }
                val t = h1 + c + dp
                h1 = h2 + d + ep
                h2 = h3 + e + ap
                h3 = h4 + a + bp
                h4 = h0 + b + cp
                h0 = t
            }
            val out = ByteArray(20)
            for ((i, h) in intArrayOf(h0, h1, h2, h3, h4).withIndex()) {
                for (k in 0 until 4) out[i * 4 + k] = (h ushr (8 * k)).toByte()
            }
            return out
        }
    }
}
