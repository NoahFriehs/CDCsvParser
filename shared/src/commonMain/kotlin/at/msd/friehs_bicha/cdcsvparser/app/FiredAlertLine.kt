package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate

/**
 * ONE FIRED line of the core's alert pass - the ONLY part of the alert
 * check that crosses the C boundary (the state, the prices and the math
 * never do). The core decides, the app renders: this class only parses
 * the line, it never recomputes a value the core already owns.
 *
 * `FIRED;PRICE;<id>;<symbol>;<ABOVE|BELOW>;<thresholdEur>;<priceEur>`
 * `FIRED;GOAL;<id>;<label>;<metric>;<currentEur>;<targetEur>`
 * `FIRED;BUDGET;<id>;<category>;<80|100>;<spentEur>;<limitEur>`
 * `FIRED;RAISE;<creditor>;<mandate>;<partner>;<prevEur>;<lastEur>;<lastDay>`
 * (texts are `;;`-escaped, the single shared escape rule of the line
 * format, an empty text "-"; RAISE carries 8 fields, the others 7.)
 */
sealed interface FiredLine {
    val id: String

    data class Price(
        override val id: String,
        val symbol: String,
        val direction: AlertDirection,
        val thresholdEur: Double,
        val priceEur: Double,
    ) : FiredLine

    data class Goal(
        override val id: String,
        val label: String,
        val metric: GoalMetric,
        /** SIGNED: the metric's value can legitimately be negative. */
        val currentEur: Double,
        val targetEur: Double,
    ) : FiredLine

    data class Budget(
        override val id: String,
        /** A [SpendingLines.CATEGORIES] token. */
        val category: String,
        /** 80 or 100 (percent of the limit reached). */
        val level: Int,
        val spentEur: Double,
        val limitEur: Double,
    ) : FiredLine

    /** A direct-debit mandate got dearer: its newest payment over the one before. */
    data class Raise(
        val creditor: String,
        val mandate: String,
        /** The payee's name; empty when the bank row named none. */
        val partner: String,
        val prevEur: Double,
        val lastEur: Double,
        val lastDay: LocalDate,
    ) : FiredLine {
        /** One notification per mandate: a later raise replaces the earlier one. */
        override val id: String get() = "$creditor/$mandate"
    }

    companion object {
        const val PREFIX = "FIRED"
        private const val KIND_PRICE = "PRICE"
        private const val KIND_GOAL = "GOAL"
        private const val KIND_BUDGET = "BUDGET"
        private const val KIND_RAISE = "RAISE"
        private const val MAX_ID_LENGTH = 64
        private const val MAX_SYMBOL_LENGTH = 16
        private const val MAX_LABEL_LENGTH = 512

        /**
         * Parses one core FIRED line. null = not a FIRED line, or the
         * shape violates the contract (the core never emits one - a
         * null here is a contract drift, not an expected state).
         */
        fun parse(line: String): FiredLine? {
            val f = LiabilityLine.splitLine(line)
            if (f.size == 8 && f[0] == PREFIX && f[1] == KIND_RAISE) return raiseOf(f)
            if (f.size != 7 || f[0] != PREFIX) return null
            val kind = f[1]
            if (kind != KIND_PRICE && kind != KIND_GOAL && kind != KIND_BUDGET) return null
            val id = f[2]
            if (id.isEmpty() || id.length > MAX_ID_LENGTH || id.any { !it.isLetterOrDigit() && it != '-' }) return null
            if (kind == KIND_BUDGET) {
                if (f[3] !in SpendingLines.CATEGORIES) return null
                val level = f[4].toIntOrNull()?.takeIf { it == 80 || it == 100 } ?: return null
                val spent = parseFinite(f[5]) ?: return null
                val limit = parseFinite(f[6]) ?: return null
                return Budget(id, f[3], level, spent, limit)
            }
            if (kind == KIND_PRICE) {
                val symbol = f[3]
                if (symbol.isEmpty() || symbol.length > MAX_SYMBOL_LENGTH || symbol.any { !it.isLetterOrDigit() }) return null
                val direction = AlertDirection.fromToken(f[4]) ?: return null
                val threshold = parseFinite(f[5]) ?: return null
                val price = parseFinite(f[6]) ?: return null
                return Price(id, symbol, direction, threshold, price)
            }
            val label = f[3]
            if (label.isEmpty() || label.length > MAX_LABEL_LENGTH) return null
            val metric = GoalMetric.fromToken(f[4]) ?: return null
            val current = parseFinite(f[5]) ?: return null
            val target = parseFinite(f[6]) ?: return null
            return Goal(id, label, metric, current, target)
        }

        private fun raiseOf(f: List<String>): Raise? {
            fun text(token: String) = if (token == "-") "" else token
            val mandate = text(f[3]).ifEmpty { return null }
            val prev = parseFinite(f[5]) ?: return null
            val last = parseFinite(f[6]) ?: return null
            val day = runCatching { LocalDate.parse(f[7]) }.getOrNull() ?: return null
            return Raise(text(f[2]), mandate, text(f[4]), prev, last, day)
        }

        private fun parseFinite(token: String): Double? {
            val value = token.toDoubleOrNull() ?: return null
            return if (value.isFinite()) value else null
        }
    }
}
