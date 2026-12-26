package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.math.abs

/**
 * The user's mark on an incoming transfer someone else sent (sheet kind
 * `GI`): a gift (the donor's cost and purchase day carry over; none entered =
 * cost 0) or a payment (income at the arrival value). The core finds the row
 * by coin + minute + amount, which survive a re-import.
 */
data class ReceivedMark(
    val coin: String,
    /** "YYYY-MM-DD HH:MM", the row's time as the core holds it. */
    val minute: String,
    val amount: Double,
    val gift: Boolean,
    val basisEur: Double? = null,
    val acqDay: LocalDate? = null,
) {
    val id: String get() = idOf(coin, minute, amount)

    fun line(): String =
        "$KIND;$id;$coin;$minute;${LiabilityLine.formatDecimal(amount)};${if (gift) "GIFT" else "INCOME"};" +
            (basisEur?.takeIf { gift && acqDay != null }?.let(LiabilityLine::formatDecimal) ?: "-") + ";" +
            (acqDay?.takeIf { gift && basisEur != null }?.toString() ?: "-")

    companion object {
        const val KIND = "GI"

        /** The row's minute key: the core's date fields. */
        fun minuteOf(date: LocalDateTime): String = DAY_MINUTE.format(date)

        /** The sheet id: letters, digits and '-' only. */
        fun idOf(coin: String, minute: String, amount: Double): String =
            (coin + "-" + minute + "-" + LiabilityLine.formatDecimal(amount)).replace(Regex("[^A-Za-z0-9]"), "-")

        /** The delete key of the mark on that row. */
        fun keyOf(coin: String, minute: String, amount: Double): String = KIND + idOf(coin, minute, amount)

        /** Two texts of one amount differ by a unit of the sixth decimal at most (the core matches as loosely). */
        private const val AMOUNT_TOLERANCE = 1.1e-6

        /** The mark on that row among [marks]. */
        fun on(marks: List<ReceivedMark>, coin: String, minute: String, amount: Double): ReceivedMark? =
            marks.filter { it.coin == coin && it.minute == minute && abs(it.amount - amount) <= AMOUNT_TOLERANCE }
                .minByOrNull { abs(it.amount - amount) }

        fun parse(line: String): ReceivedMark? {
            val f = line.split(';')
            if (f.size != 8 || f[0] != KIND || f[5] !in setOf("GIFT", "INCOME")) return null
            val amount = f[4].toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null
            val basis = if (f[6] == "-") null else f[6].toDoubleOrNull() ?: return null
            val day = if (f[7] == "-") null else runCatching { LocalDate.parse(f[7]) }.getOrNull() ?: return null
            return ReceivedMark(f[2], f[3], amount, f[5] == "GIFT", basis, day)
        }
    }
}
