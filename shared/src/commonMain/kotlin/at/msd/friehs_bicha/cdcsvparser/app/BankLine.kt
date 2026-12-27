package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.Decimal
import kotlinx.datetime.LocalDate

/** One bank account as the core's `BANK` query reports it (EUR). */
data class BankAccount(
    val name: String,
    /** The statement's net flow, or anchored on the user's known balance. */
    val balance: Double,
    /** The account's share of the Spending total (its classified spend and cash). */
    val spent: Double,
    val inflow: Double,
    val outflow: Double,
    /** true = derived from a balance the user entered ("BK"), false = from the rows alone. */
    val anchored: Boolean,
    val firstDay: LocalDate?,
) {
    /** The depot whose cash the user entered; null = a bank account. */
    val depot: String? get() = DepotCashLine.depotOf(name)
}

/** The `BANK` query: the accounts + whether a card scope beside them exists. */
data class BankSummary(val accounts: List<BankAccount>, val cardRows: Int) {
    val balance: Double get() = accounts.sumOf { it.balance }

    /** Without the cash at brokers: the accounts a statement was imported of. */
    val banks: List<BankAccount> get() = accounts.filter { it.depot == null }
    val spent: Double get() = accounts.sumOf { it.spent }
    /** What the cards spent: the spending [days] (card and bank, `SPENDDAYS`) less the accounts' share. */
    fun cardSpent(days: List<Pair<LocalDate, Double>>): Double {
        val eur = days.sumOf { it.second } - spent
        return if (kotlin.math.abs(eur) < 0.005) 0.0 else eur
    }

    val anchored: Boolean get() = banks.isNotEmpty() && banks.all { it.anchored }

    companion object {
        val EMPTY = BankSummary(emptyList(), 0)

        /** null = a line off the contract. */
        fun parse(lines: List<String>): BankSummary? {
            val accounts = mutableListOf<BankAccount>()
            var cardRows = 0
            for (line in lines) {
                val f = LiabilityLine.splitLine(line)
                when (f.firstOrNull()) {
                    "BANK" -> {
                        if (f.size != 8) return null
                        val numbers = f.subList(2, 6).map { it.toDoubleOrNull() ?: return null }
                        val day = f[7].takeIf { it.isNotEmpty() }?.let { dayOf(it) ?: return null }
                        accounts += BankAccount(
                            f[1], numbers[0], numbers[1], numbers[2], numbers[3], f[6] == "1", day,
                        )
                    }
                    "CARDROWS" -> cardRows = f.getOrNull(1)?.toIntOrNull() ?: return null
                    else -> return null
                }
            }
            return BankSummary(accounts, cardRows)
        }

        /** The `BANKSERIES` lines `BD;<day>;<eur>`, in day order; bad lines are skipped. */
        fun parseSeries(lines: List<String>): List<Pair<LocalDate, Double>> = lines.mapNotNull { line ->
            val f = line.split(';')
            if (f.size != 3 || f[0] != "BD") return@mapNotNull null
            val day = dayOf(f[1]) ?: return@mapNotNull null
            val eur = f[2].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
            day to eur
        }

        internal fun dayOf(s: String): LocalDate? = try {
            LocalDate.parse(s)
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}

/**
 * A bank account's balance the user knows on one day, the sheet kind "BK":
 * `BK;<id>;<account>;<YYYY-MM-DD>;<eur>` (the core validates and owns it).
 * One entry per account: [idFor] gives the account its stable id.
 */
data class BankBalanceLine(val id: String, val account: String, val day: LocalDate, val eur: Double) {
    fun toLine(): String =
        "$KIND;$id;${LiabilityLine.escapeField(account)};$day;${signedCents(eur)}"

    companion object {
        const val KIND = "BK"

        /** Signed (an overdrawn account), cents: the shared formatter clamps at 0. */
        internal fun signedCents(eur: Double): String =
            Decimal.rounded(eur, 2)

        /** A stable id per account name (the sheet upserts by id). */
        fun idFor(account: String): String = "bk-" + account.hashCode().toUInt().toString(16)

        fun parse(line: String): BankBalanceLine? {
            val f = LiabilityLine.splitLine(line)
            if (f.size != 5 || f[0] != KIND || f[2].isEmpty()) return null
            val day = BankSummary.dayOf(f[3]) ?: return null
            val eur = f[4].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
            return BankBalanceLine(f[1], f[2], day, eur)
        }
    }
}
