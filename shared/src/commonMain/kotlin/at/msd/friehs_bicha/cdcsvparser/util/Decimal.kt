package at.msd.friehs_bicha.cdcsvparser.util

/**
 * Plain decimal text for core lines and edit fields, without a big-number
 * type: a double's shortest text ([Double.toString], the digits the JDK's
 * `BigDecimal.valueOf` takes) is re-scaled digit by digit, so
 * the result never shows an exponent and matches what `BigDecimal`'s
 * `setScale(HALF_UP)` / `stripTrailingZeros` / `toPlainString` wrote.
 */
object Decimal {

    /** [v] in plain digits, trailing zeros kept ("1.0", "0.000010"). */
    fun plain(v: Double): String = parse(v.toString()).toPlain()

    /** [v] in plain digits, trailing zeros and a bare dot dropped ("1", "0.00001"). */
    fun trimmed(v: Double): String = parse(v.toString()).stripped().toPlain()

    /** [v] rounded half-up to at most [maxDecimals] decimals, trailing zeros dropped. */
    fun rounded(v: Double, maxDecimals: Int): String = parse(v.toString()).scaledTo(maxDecimals).stripped().toPlain()

    /** A decimal [text] (an exponent allowed: "1.5e-7") in plain digits, trailing zeros dropped. */
    fun trimmed(text: String): String = parse(text).stripped().toPlain()

    /** Sign, unscaled digits without leading zeros ("0" for zero) and the decimal scale. */
    private class Dec(val negative: Boolean, val digits: String, val scale: Int) {

        fun scaledTo(newScale: Int): Dec {
            if (newScale >= scale) return of(negative, digits + "0".repeat(newScale - scale), newScale)
            val drop = scale - newScale
            val padded = digits.padStart(drop + 1, '0')
            val kept = padded.dropLast(drop)
            val roundUp = padded[padded.length - drop] >= '5'
            return of(negative, if (roundUp) increment(kept) else kept, newScale)
        }

        fun stripped(): Dec {
            if (digits == "0") return ZERO
            val trimmed = digits.trimEnd('0')
            return Dec(negative, trimmed, scale - (digits.length - trimmed.length))
        }

        fun toPlain(): String {
            val sign = if (negative) "-" else ""
            if (scale <= 0) return sign + digits + (if (digits == "0") "" else "0".repeat(-scale))
            val padded = digits.padStart(scale + 1, '0')
            return sign + padded.dropLast(scale) + "." + padded.takeLast(scale)
        }
    }

    private val ZERO = Dec(false, "0", 0)

    private fun of(negative: Boolean, digits: String, scale: Int): Dec {
        val d = digits.trimStart('0').ifEmpty { "0" }
        // Zero carries no sign.
        return Dec(negative && d != "0", d, scale)
    }

    private fun increment(digits: String): String {
        val chars = digits.toCharArray()
        var i = chars.size - 1
        while (i >= 0) {
            if (chars[i] != '9') {
                chars[i] = chars[i] + 1
                return chars.concatToString()
            }
            chars[i] = '0'
            i--
        }
        return "1" + chars.concatToString()
    }

    private fun parse(text: String): Dec {
        var s = text.trim()
        val negative = s.startsWith('-')
        if (s.startsWith('-') || s.startsWith('+')) s = s.substring(1)
        val e = s.indexOfFirst { it == 'e' || it == 'E' }
        val exponent = if (e >= 0) s.substring(e + 1).removePrefix("+").toInt() else 0
        val mantissa = if (e >= 0) s.substring(0, e) else s
        val dot = mantissa.indexOf('.')
        val fraction = if (dot >= 0) mantissa.length - dot - 1 else 0
        val digits = mantissa.replace(".", "")
        require(digits.isNotEmpty() && digits.all { it in '0'..'9' }) { "not a decimal: $text" }
        return of(negative, digits, fraction - exponent)
    }
}
