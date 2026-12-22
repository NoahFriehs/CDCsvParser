package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.math.max

/** The characters a locale writes numbers with. */
internal data class NumberSymbols(
    val decimal: String,
    val grouping: String,
    val percentPrefix: String = "",
    val percentSuffix: String = "%",
) {
    companion object {
        /** The locale-free form. */
        val ROOT = NumberSymbols(".", ",")
    }
}

/**
 * Number text in pure Kotlin, for a platform without the JDK formatters:
 * the same digits, rounding and signs as `String.format` and
 * `DecimalFormat` (which keep the minus of a value rounded to zero).
 */
internal object NumberText {

    private fun isNegative(value: Double) = value < 0 || (value == 0.0 && 1 / value < 0)

    /** `%.Nf`: half-up, no grouping. */
    fun fixed(value: Double, decimals: Int, symbols: NumberSymbols): String {
        if (value.isNaN()) return "NaN"
        val sign = if (isNegative(value)) "-" else ""
        if (value.isInfinite()) return sign + "Infinity"
        return sign + Decimal.magnitude(value, decimals, halfEven = false).replace(".", symbols.decimal)
    }

    /** `%.Ng`: [digits] significant digits half-up, an exponent outside 1e-4..1e[digits]. */
    fun significant(value: Double, digits: Int): String {
        if (value.isNaN() || value.isInfinite()) return fixed(value, 0, NumberSymbols.ROOT)
        if (value == 0.0) return fixed(value, digits - 1, NumberSymbols.ROOT)
        val sign = if (value < 0) "-" else ""
        val (all, power) = Decimal.scientific(value)
        var kept = all.take(digits).padEnd(digits, '0')
        var exponent = power
        if (all.length > digits && all[digits] >= '5') {
            val up = (kept.toLong() + 1).toString()
            // 9.99 -> 10.0: one digit more, one power up.
            if (up.length > digits) exponent++
            kept = up.take(digits)
        }
        if (exponent < -4 || exponent >= digits) {
            val mantissa = if (digits > 1) kept.take(1) + "." + kept.drop(1) else kept
            val size = (if (exponent < 0) -exponent else exponent).toString().padStart(2, '0')
            return sign + mantissa + "e" + (if (exponent < 0) "-" else "+") + size
        }
        val whole = if (exponent < 0) "0" else kept.take(exponent + 1)
        val fraction = if (exponent < 0) "0".repeat(-exponent - 1) + kept else kept.drop(exponent + 1)
        return sign + whole + if (fraction.isEmpty()) "" else ".$fraction"
    }

    /** Digits with [minDecimals]..[maxDecimals] decimals, half-even. */
    fun number(value: Double, minDecimals: Int, maxDecimals: Int, grouping: Boolean, symbols: NumberSymbols): String {
        if (value.isNaN()) return "NaN"
        val sign = if (isNegative(value)) "-" else ""
        if (value.isInfinite()) return "$sign∞"
        val text = Decimal.magnitude(value, maxDecimals, halfEven = true)
        val whole = text.substringBefore('.')
        val fraction = text.substringAfter('.', "")
        val shown = fraction.take(max(minDecimals, fraction.trimEnd('0').length))
        val grouped = if (grouping) whole.reversed().chunked(3).joinToString(symbols.grouping.reversed()).reversed() else whole
        return sign + grouped + if (shown.isEmpty()) "" else symbols.decimal + shown
    }

    fun percent(fraction: Double, maxDecimals: Int, symbols: NumberSymbols): String {
        // Shifted as text: fraction * 100 would add binary noise.
        val hundredfold = if (fraction.isNaN() || fraction.isInfinite()) fraction else "${fraction}".shifted2()
        val text = number(hundredfold, 0, maxDecimals, grouping = true, symbols)
        val sign = if (text.startsWith('-')) "-" else ""
        return sign + symbols.percentPrefix + text.removePrefix("-") + symbols.percentSuffix
    }

    private fun String.shifted2(): Double {
        val e = indexOfFirst { it == 'e' || it == 'E' }
        val mantissa = if (e < 0) this else substring(0, e)
        val exponent = if (e < 0) 0 else substring(e + 1).toInt()
        return "${mantissa}E${exponent + 2}".toDouble()
    }

    /**
     * The number [text] starts with, grouping marks skipped (what follows is
     * ignored, like `DecimalFormat.parse`); null = no number.
     */
    fun parse(text: String, symbols: NumberSymbols): Double? {
        val negative = text.startsWith('-')
        val digits = StringBuilder()
        var i = if (negative) 1 else 0
        var decimals = false
        while (i < text.length) {
            val c = text[i]
            when {
                c in '0'..'9' -> digits.append(c)
                !decimals && text.startsWith(symbols.decimal, i) -> {
                    digits.append('.')
                    decimals = true
                }
                !decimals && text.startsWith(symbols.grouping, i) -> Unit
                else -> break
            }
            i++
        }
        if (digits.none { it in '0'..'9' }) return null
        return digits.toString().toDouble().let { if (negative) -it else it }
    }
}
