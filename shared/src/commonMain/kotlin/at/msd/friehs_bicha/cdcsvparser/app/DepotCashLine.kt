package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number

/**
 * The cash at a broker or exchange as the user entered it (a [BankBalanceLine]
 * whose account is `depot:<key>`) and what the core makes of it for a month's
 * end: `DC;<id>;<account>;<day>;<eur>;<eur then|->;<counted 0|1>`.
 */
data class DepotCashLine(
    val entry: BankBalanceLine,
    /** At the end of the asked month; null = the month ends before the entry's day. */
    val thenEur: Double?,
    /** No file books this depot's cash: the net worth counts the entry. */
    val counted: Boolean,
) {
    companion object {
        private const val PREFIX = "depot:"

        /** The depot key of an entry's account; null = a bank account. */
        fun depotOf(account: String): String? = account.takeIf { it.startsWith(PREFIX) }?.substring(PREFIX.length)?.takeIf { it.isNotEmpty() }

        fun accountOf(depot: String): String = PREFIX + depot

        /** The name the depot [key] shows under ([names] = the `DEPOTNAMES` lines). */
        fun shownName(key: String, names: List<String>): String = depotNames(names).firstOrNull { it.first == key }?.second ?: key

        private fun depotNames(lines: List<String>): List<Pair<String, String>> =
            lines.map { LiabilityLine.splitLine(it) }.filter { it.size == 3 && it[0] == "DN" }.map { it[1] to it[2] }

        fun query(until: YearMonth, depot: String): String =
            "DEPOTCASH;${until.year}-${until.month.number.toString().padStart(2, '0')};${LiabilityLine.escapeField(depot)}"

        fun parse(lines: List<String>): DepotCashLine? {
            val f = LiabilityLine.splitLine(lines.firstOrNull() ?: return null)
            if (f.size != 7 || f[0] != "DC") return null
            val day = BankSummary.dayOf(f[3]) ?: return null
            val eur = f[4].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            return DepotCashLine(BankBalanceLine(f[1], f[2], day, eur), f[5].toDoubleOrNull(), f[6] == "1")
        }

        /**
         * A new entry for the depot shown as [depot]. It names the place's own
         * key ([names] = the `DEPOTNAMES` lines): a later rename keeps it.
         */
        fun entryFor(depot: String, names: List<String>, day: LocalDate, eur: Double): BankBalanceLine {
            val keys = depotNames(names).filter { it.second == depot }.map { it.first }
            val account = accountOf(keys.firstOrNull { it == depot } ?: keys.firstOrNull() ?: depot)
            return BankBalanceLine(BankBalanceLine.idFor(account), account, day, eur)
        }
    }
}
