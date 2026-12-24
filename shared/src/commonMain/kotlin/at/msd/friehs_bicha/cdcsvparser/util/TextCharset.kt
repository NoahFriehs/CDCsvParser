package at.msd.friehs_bicha.cdcsvparser.util

const val UTF8 = "UTF-8"
const val CP1252 = "windows-1252"
const val UTF16LE = "UTF-16LE"
const val UTF16BE = "UTF-16BE"

/** The encodings a picked text file can be read in. */
val TEXT_CHARSETS = listOf(UTF8, CP1252, UTF16LE, UTF16BE)

/**
 * UTF-16 by its byte order mark (Austrian bank apps export it; without the
 * check it "decodes" as Windows-1252 with a NUL between the letters), UTF-8
 * when the bytes are valid UTF-8, else the Windows code page German bank
 * exports use.
 */
fun detectCharset(bytes: ByteArray): String = when {
    bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> UTF16LE
    bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> UTF16BE
    // Without the mark: every other byte of Latin text is a NUL (valid UTF-8, too).
    looksUtf16(bytes, nulAt = 1) -> UTF16LE
    looksUtf16(bytes, nulAt = 0) -> UTF16BE
    else -> try {
        bytes.decodeToString(throwOnInvalidSequence = true)
        UTF8
    } catch (e: CharacterCodingException) {
        CP1252
    }
}

private fun looksUtf16(bytes: ByteArray, nulAt: Int): Boolean {
    val pairs = minOf(bytes.size / 2, 256)
    if (pairs < 4) return false
    val nuls = (0 until pairs).count { bytes[2 * it + nulAt] == 0.toByte() }
    return nuls > pairs * 0.8 && (0 until pairs).none { bytes[2 * it + 1 - nulAt] == 0.toByte() }
}

/**
 * [bytes] as text in one of [TEXT_CHARSETS]; what does not decode becomes
 * U+FFFD. A byte order mark stays as U+FEFF, which every reader strips.
 */
fun decodeText(bytes: ByteArray, charset: String): String = when (charset) {
    UTF8 -> bytes.decodeToString()
    CP1252 -> decodeCp1252(bytes)
    UTF16LE -> decodeUtf16(bytes, bigEndian = false)
    UTF16BE -> decodeUtf16(bytes, bigEndian = true)
    else -> throw IllegalArgumentException("unknown charset $charset")
}

/** The lines of [text], without the empty one after a final line break. */
fun textLines(text: String): List<String> = text.lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }

private const val REPLACEMENT = '\uFFFD'

/** 0x80..0x9F of the Windows code page; the rest is Latin-1. */
private const val CP1252_HIGH =
    "\u20AC\uFFFD\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u0160\u2039\u0152\uFFFD\u017D\uFFFD" +
        "\uFFFD\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u0161\u203A\u0153\uFFFD\u017E\u0178"

private fun decodeCp1252(bytes: ByteArray): String = buildString(bytes.size) {
    for (b in bytes) {
        val code = b.toInt() and 0xFF
        append(if (code in 0x80..0x9F) CP1252_HIGH[code - 0x80] else code.toChar())
    }
}

private fun decodeUtf16(bytes: ByteArray, bigEndian: Boolean): String = buildString(bytes.size / 2 + 1) {
    fun unit(at: Int): Char {
        val first = bytes[at].toInt() and 0xFF
        val second = bytes[at + 1].toInt() and 0xFF
        return (if (bigEndian) (first shl 8) or second else (second shl 8) or first).toChar()
    }
    var i = 0
    while (i + 1 < bytes.size) {
        val c = unit(i)
        i += 2
        when {
            c.isHighSurrogate() && i + 1 < bytes.size && unit(i).isLowSurrogate() -> {
                append(c)
                append(unit(i))
                i += 2
            }
            c.isSurrogate() -> append(REPLACEMENT)
            else -> append(c)
        }
    }
    // Half a character at the end of a cut file.
    if (i < bytes.size) append(REPLACEMENT)
}
