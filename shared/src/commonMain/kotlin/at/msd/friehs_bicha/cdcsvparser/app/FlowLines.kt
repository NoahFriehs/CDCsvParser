package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/**
 * The core's cash flows (`coreQuery("FLOWS")`): per month income, spend,
 * fees, cash, investing, internal transfers and the saved rest, the
 * destinations, the links between bank rows and broker / card rows, the
 * outflows nothing explains, the direct-debit mandates, salaries, fees per
 * year, the newest row per source, the measured FIRE figures and each bank
 * month's money split for the Sankey. Parsed thin
 * and pure (JVM-tested); the classification is the core's. Years are a
 * fold of the months - nothing is computed twice.
 */
object FlowLines {

    enum class Kind { INVEST, INTERNAL, SPEND, INCOME, FEE, CASH, UNKNOWN }

    enum class How { EXACT, COVER, PARTNER, SETTLED, BATCH, TOPUP, TAUGHT }

    /** A money-flow part's side: money in, money out, or own accounts (outside the balance). */
    enum class Side { IN, OUT, OWN }

    /** The money-flow part kinds (`FS` lines). */
    enum class FlowKind { INCOME, CARD, SPEND, FEE, CASH, INVEST, SAVE, INTERNAL }

    /**
     * One part of a bank month's money: [label] is a partner, a spend
     * category token (CARD), a broker's source tag (INVEST) or empty. Signed:
     * a negative OUT part is money in (a refund, a payout, a negative save).
     */
    data class Flow(val month: YearMonth, val side: Side, val kind: FlowKind, val label: String, val eur: Double)

    /** One month (or a folded year) of the flows, EUR. */
    data class Month(
        val month: YearMonth,
        val incomeEur: Double,
        val spendEur: Double,
        val feesEur: Double,
        val cashEur: Double,
        val investEur: Double,
        val internalEur: Double,
        val saveEur: Double,
        /** Inside the bank data's span: income and save are known. */
        val bank: Boolean,
    )

    data class Year(
        val year: Int,
        val incomeEur: Double,
        val spendEur: Double,
        val feesEur: Double,
        val cashEur: Double,
        val investEur: Double,
        val internalEur: Double,
        val saveEur: Double,
        val bankMonths: Int,
        val months: Int,
    ) {
        /** No month of the year has bank data: income and save are unknown. */
        val needsBank: Boolean get() = bankMonths == 0
    }

    data class Destination(
        val kind: Kind,
        val name: String,
        val eur: Double,
        val rows: Int,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
    )

    data class Link(
        val bankKey: String,
        val kind: Kind,
        val how: How,
        val day: LocalDate,
        val eur: Double,
        val text: String,
        val otherKey: String?,
        val otherDay: LocalDate?,
        val otherEur: Double,
        val otherSource: String?,
        /** The user's ruling behind it (its sheet id), null = derived. */
        val taughtId: String?,
    )

    data class Unmatched(
        val bankKey: String,
        val day: LocalDate,
        val eur: Double,
        val partner: String,
        val purpose: String,
        val recurring: Boolean,
        /** The [Recipient.name] it belongs to. */
        val recipient: String,
    )

    /** Who got money the app has no link, ruling or category for; [eur] is the sum of the [payments], positive. */
    data class Recipient(
        val name: String,
        val payments: Int,
        val eur: Double,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
        val recurring: Boolean,
        val ibans: List<String>,
    )

    data class Subscription(
        val creditor: String,
        val mandate: String,
        val partner: String,
        val payments: Int,
        val lastEur: Double,
        val prevEur: Double,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
        val raised: Boolean,
    )

    data class Salary(
        val partnerKey: String,
        val partner: String,
        val payments: Int,
        val last12mEur: Double,
        val typicalEur: Double,
        val lastDay: LocalDate,
    )

    /** Who pays now ([current]) and who no longer does ([past]). */
    data class Salaries(val current: List<Salary> = emptyList(), val past: List<Salary> = emptyList()) {
        val isEmpty: Boolean get() = current.isEmpty() && past.isEmpty()
    }

    data class Jump(val partnerKey: String, val day: LocalDate, val beforeEur: Double, val afterEur: Double)

    data class FeeYear(val year: Int, val eur: Double, val rows: Int)

    data class Fresh(val source: String, val lastDay: LocalDate, val rows: Int)

    data class Measured(val expensesMonthlyEur: Double, val savingsMonthlyEur: Double, val months: Int)

    data class Candidate(val otherKey: String, val day: LocalDate, val eur: Double, val source: String, val text: String)

    /**
     * What the user keeps another account for; it decides what a transfer is
     * that no broker row explains. OWN = a move, INVEST = an investment, CARD =
     * spending until a card import covers the month, NONE = not the user's.
     */
    enum class OwnUse { OWN, INVEST, CARD, NONE }

    data class OwnAccount(val id: String, val iban: String, val label: String, val use: OwnUse = OwnUse.OWN)

    /** An account under a name that stands on several IBANs: the user's own? */
    data class Suggested(
        val name: String,
        val iban: String,
        val rows: Int,
        val outEur: Double,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
    )

    /**
     * An account "for investing" the core found by itself: [inFile] = an imported
     * file names it, else its transfers match the deposits of [depot]. An
     * [OwnAccount] for the IBAN replaces it.
     */
    data class Found(
        val name: String,
        val iban: String,
        val depot: String,
        val inFile: Boolean,
        val rows: Int,
        val outEur: Double,
        val firstDay: LocalDate,
        val lastDay: LocalDate,
    )

    data class Data(
        val months: List<Month>,
        val destinations: List<Destination>,
        val links: List<Link>,
        val unmatched: List<Unmatched>,
        val subscriptions: List<Subscription>,
        val salaries: List<Salary>,
        val jumps: List<Jump>,
        val fees: List<FeeYear>,
        val fresh: List<Fresh>,
        val measured: Measured?,
        /** The bank months' money split (only months inside the bank span). */
        val flows: List<Flow>,
        /** Bank rows in another currency, left out. */
        val foreign: Int,
        val noBank: Boolean,
        val suggested: List<Suggested> = emptyList(),
        val recipients: List<Recipient> = emptyList(),
        val found: List<Found> = emptyList(),
    ) {
        /** Who pays money in. The other destinations are where it goes. */
        val sources: List<Destination> get() = destinations.filter { it.kind == Kind.INCOME }

        val isEmpty: Boolean get() = months.isEmpty()
        /** The months folded per year (computed once, off the screen's main thread by the first reader). */
        val years: List<Year> by lazy { years(months) }
        val salariesByAge: Salaries get() = salariesByAge(salaries, fresh.firstOrNull { it.source == BANK_SOURCE }?.lastDay)
    }

    /** The bank rows' source tag in the `FF` lines. */
    private const val BANK_SOURCE = "bank"

    /**
     * An employer whose last payment is more than 12 months before the newest
     * bank row is a past one. Counted from the data, not from today: a bank
     * export not renewed for a year must not end every salary.
     */
    fun salariesByAge(salaries: List<Salary>, newestBankDay: LocalDate?): Salaries {
        val newest = listOfNotNull(newestBankDay, salaries.maxOfOrNull { it.lastDay }).maxOrNull() ?: return Salaries()
        val (current, past) = salaries.partition { it.lastDay >= newest.minusMonths(12) }
        return Salaries(current, past.sortedByDescending { it.lastDay })
    }

    const val MARK_KIND = "FL"
    const val OWN_KIND = "OA"

    /** Every line off the contract is skipped (a newer core's extra kinds too). */
    fun parse(lines: List<String>): Data {
        val months = mutableListOf<Month>()
        val destinations = mutableListOf<Destination>()
        val links = mutableListOf<Link>()
        val unmatched = mutableListOf<Unmatched>()
        val subscriptions = mutableListOf<Subscription>()
        val salaries = mutableListOf<Salary>()
        val jumps = mutableListOf<Jump>()
        val fees = mutableListOf<FeeYear>()
        val fresh = mutableListOf<Fresh>()
        val flows = mutableListOf<Flow>()
        val suggested = mutableListOf<Suggested>()
        val recipients = mutableListOf<Recipient>()
        val found = mutableListOf<Found>()
        var measured: Measured? = null
        var foreign = 0
        var noBank = false
        val dropped = DroppedLines("FlowLines")
        for (line in lines) {
            val f = LiabilityLine.splitLine(line)
            when (f[0]) {
                "FM" -> dropped.read("FM", monthOf(f))?.let { months += it }
                "FS" -> dropped.read("FS", flowOf(f))?.let { flows += it }
                "FD" -> dropped.read("FD", destinationOf(f))?.let { destinations += it }
                "FK" -> dropped.read("FK", linkOf(f))?.let { links += it }
                "FU" -> dropped.read("FU", unmatchedOf(f))?.let { unmatched += it }
                "FA" -> dropped.read("FA", subscriptionOf(f))?.let { subscriptions += it }
                "FP" -> dropped.read("FP", salaryOf(f))?.let { salaries += it }
                "FJ" -> if (dropped.fits("FJ", f.size == 5)) {
                    val day = dayOf(f[2])
                    val before = num(f[3])
                    val after = num(f[4])
                    if (day != null && before != null && after != null) jumps += Jump(text(f[1]), day, before, after)
                }
                "FG" -> dropped.read("FG", recipientOf(f))?.let { recipients += it }
                "FQ" -> dropped.read("FQ", suggestedOf(f))?.let { suggested += it }
                "FX" -> dropped.read("FX", foundOf(f))?.let { found += it }
                "FE" -> if (dropped.fits("FE", f.size == 4)) {
                    val year = f[1].toIntOrNull()
                    val eur = num(f[2])
                    val rows = f[3].toIntOrNull()
                    if (year != null && eur != null && rows != null) fees += FeeYear(year, eur, rows)
                }
                "FF" -> if (dropped.fits("FF", f.size == 4)) {
                    val day = dayOf(f[2])
                    val rows = f[3].toIntOrNull()
                    if (day != null && rows != null) fresh += Fresh(text(f[1]), day, rows)
                }
                "FR" -> if (dropped.fits("FR", f.size == 4)) {
                    val e = num(f[1])
                    val s = num(f[2])
                    val m = f[3].toIntOrNull()
                    if (e != null && s != null && m != null) measured = Measured(e, s, m)
                }
                "FW" -> when (f.getOrNull(1)) {
                    "FOREIGN" -> foreign = f.getOrNull(2)?.toIntOrNull() ?: foreign
                    "NOBANK" -> noBank = true
                }
            }
        }
        dropped.report()
        return Data(
            months, destinations, links, unmatched, subscriptions, salaries, jumps, fees, fresh, measured, flows,
            foreign, noBank, suggested, recipients, found,
        )
    }

    /** The months folded per calendar year, oldest first. */
    fun years(months: List<Month>): List<Year> = months.groupBy { it.month.year }.sortedByKey().map { (year, list) ->
        Year(
            year = year,
            incomeEur = list.sumOf { it.incomeEur },
            spendEur = list.sumOf { it.spendEur },
            feesEur = list.sumOf { it.feesEur },
            cashEur = list.sumOf { it.cashEur },
            investEur = list.sumOf { it.investEur },
            internalEur = list.sumOf { it.internalEur },
            // Without bank data a month's income is unknown: its card spending is no loss.
            saveEur = list.filter { it.bank }.sumOf { it.saveEur },
            bankMonths = list.count { it.bank },
            months = list.size,
        )
    }

    /** The months of [year] (the year drill). */
    fun monthsOf(months: List<Month>, year: Int): List<Month> = months.filter { it.month.year == year }

    /** The `FLOWCAND` lines `FO;<otherKey>;<day>;<eur>;<source>;<text>`. */
    fun parseCandidates(lines: List<String>): List<Candidate> = lines.mapNotNull { line ->
        val f = LiabilityLine.splitLine(line)
        if (f.size != 6 || f[0] != "FO") return@mapNotNull null
        val day = dayOf(f[2]) ?: return@mapNotNull null
        val eur = num(f[3]) ?: return@mapNotNull null
        Candidate(f[1], day, eur, text(f[4]), text(f[5]))
    }

    /**
     * The ruling on one bank row: a link to [otherKey] with [kind], a re-tag
     * ([otherKey] null) or, with [kind] null, a rejection of the derived link.
     */
    fun markLine(id: String, bankKey: String, otherKey: String?, kind: Kind?): String =
        "$MARK_KIND;$id;${LiabilityLine.escapeField(bankKey)};" +
            (otherKey?.let { LiabilityLine.escapeField(it) } ?: "-") + ";" + (kind?.name ?: "NONE")

    /** A stable sheet id per bank row (the core keeps one ruling per row anyway). */
    fun markId(bankKey: String): String = "fl-" + bankKey.hashCode().toUInt().toString(16)

    /** Upper case without spaces; null unless 15-34 letters and digits, two letters first. */
    fun normalizeIban(raw: String): String? {
        val iban = raw.filter { it != ' ' }.uppercase()
        if (iban.length !in 15..34 || !iban.all { it in 'A'..'Z' || it in '0'..'9' }) return null
        if (!iban[0].isLetter() || !iban[1].isLetter()) return null
        return iban
    }

    /** A stable sheet id per IBAN: a second answer replaces the first. */
    fun ownId(iban: String): String = "oa-" + (normalizeIban(iban) ?: iban).hashCode().toUInt().toString(16)

    /** The id an own account is stored under once its IBAN was edited to [iban]. */
    fun idAfterEdit(before: OwnAccount?, iban: String): String =
        before?.takeIf { (normalizeIban(it.iban) ?: it.iban) == (normalizeIban(iban) ?: iban) }?.id ?: ownId(iban)

    /**
     * `OA;<id>;<IBAN>;<label|->[;<INVEST|CARD|NONE>]`; the IBAN must pass
     * [normalizeIban]. A plain own account has no fifth field: older builds read it.
     */
    fun ownAccountLine(id: String, iban: String, label: String, use: OwnUse = OwnUse.OWN): String =
        "$OWN_KIND;$id;${normalizeIban(iban) ?: iban};" + label.trim().ifEmpty { "-" }.let { LiabilityLine.escapeField(it) } +
            if (use == OwnUse.OWN) "" else ";${use.name}"

    fun parseOwnAccount(line: String): OwnAccount? {
        val f = LiabilityLine.splitLine(line)
        if (f.size !in 4..5 || f[0] != OWN_KIND) return null
        val use = if (f.size == 4) OwnUse.OWN else OwnUse.entries.firstOrNull { it.name == f[4] } ?: return null
        return OwnAccount(f[1], f[2], text(f[3]), use)
    }

    private fun suggestedOf(f: List<String>): Suggested? {
        if (f.size != 7) return null
        return Suggested(
            name = text(f[1]),
            iban = f[2],
            rows = f[3].toIntOrNull() ?: return null,
            outEur = num(f[4]) ?: return null,
            firstDay = dayOf(f[5]) ?: return null,
            lastDay = dayOf(f[6]) ?: return null,
        )
    }

    private fun foundOf(f: List<String>): Found? {
        if (f.size != 9 || f[4] != "FILE" && f[4] != "LINKS") return null
        return Found(
            name = text(f[1]),
            iban = f[2],
            depot = text(f[3]),
            inFile = f[4] == "FILE",
            rows = f[5].toIntOrNull() ?: return null,
            outEur = num(f[6]) ?: return null,
            firstDay = dayOf(f[7]) ?: return null,
            lastDay = dayOf(f[8]) ?: return null,
        )
    }

    private fun monthOf(f: List<String>): Month? {
        if (f.size != 10) return null
        val month = runCatching { YearMonth.parse(f[1]) }.getOrNull() ?: return null
        val n = f.subList(2, 9).map { num(it) ?: return null }
        return Month(month, n[0], n[1], n[2], n[3], n[4], n[5], n[6], f[9] == "1")
    }

    private fun flowOf(f: List<String>): Flow? {
        if (f.size != 6) return null
        val month = runCatching { YearMonth.parse(f[1]) }.getOrNull() ?: return null
        val side = runCatching { Side.valueOf(f[2]) }.getOrNull() ?: return null
        val kind = runCatching { FlowKind.valueOf(f[3]) }.getOrNull() ?: return null
        val eur = num(f[5]) ?: return null
        return Flow(month, side, kind, text(f[4]), eur)
    }

    private fun destinationOf(f: List<String>): Destination? {
        if (f.size != 7) return null
        val kind = kindOf(f[1]) ?: return null
        val eur = num(f[3]) ?: return null
        val rows = f[4].toIntOrNull() ?: return null
        val first = dayOf(f[5]) ?: return null
        val last = dayOf(f[6]) ?: return null
        return Destination(kind, text(f[2]), eur, rows, first, last)
    }

    private fun linkOf(f: List<String>): Link? {
        if (f.size != 12) return null
        val kind = kindOf(f[2]) ?: return null
        val how = runCatching { How.valueOf(f[3]) }.getOrNull() ?: return null
        val day = dayOf(f[4]) ?: return null
        val eur = num(f[5]) ?: return null
        val otherEur = num(f[9]) ?: return null
        return Link(
            f[1], kind, how, day, eur, text(f[6]), f[7].takeIf { it != "-" }, dayOf(f[8]), otherEur,
            f[10].takeIf { it != "-" }, f[11].takeIf { it != "-" },
        )
    }

    private fun unmatchedOf(f: List<String>): Unmatched? {
        if (f.size != 8) return null
        val day = dayOf(f[2]) ?: return null
        val eur = num(f[3]) ?: return null
        return Unmatched(f[1], day, eur, text(f[4]), text(f[5]), f[6] == "1", text(f[7]))
    }

    private fun recipientOf(f: List<String>): Recipient? {
        if (f.size != 8) return null
        return Recipient(
            name = text(f[1]),
            payments = f[2].toIntOrNull() ?: return null,
            eur = num(f[3]) ?: return null,
            firstDay = dayOf(f[4]) ?: return null,
            lastDay = dayOf(f[5]) ?: return null,
            recurring = f[6] == "1",
            ibans = text(f[7]).split('|').filter { it.isNotEmpty() },
        )
    }

    private fun subscriptionOf(f: List<String>): Subscription? {
        if (f.size != 10) return null
        val payments = f[4].toIntOrNull() ?: return null
        val last = num(f[5]) ?: return null
        val prev = num(f[6]) ?: return null
        val first = dayOf(f[7]) ?: return null
        val lastDay = dayOf(f[8]) ?: return null
        return Subscription(text(f[1]), text(f[2]), text(f[3]), payments, last, prev, first, lastDay, f[9] == "1")
    }

    private fun salaryOf(f: List<String>): Salary? {
        if (f.size != 7) return null
        val payments = f[3].toIntOrNull() ?: return null
        val last12m = num(f[4]) ?: return null
        val typical = num(f[5]) ?: return null
        val day = dayOf(f[6]) ?: return null
        return Salary(text(f[1]), text(f[2]), payments, last12m, typical, day)
    }

    private fun kindOf(s: String): Kind? = runCatching { Kind.valueOf(s) }.getOrNull()

    private fun num(s: String): Double? = s.toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun dayOf(s: String): LocalDate? = BankSummary.dayOf(s)

    /** "-" is the core's empty text. */
    private fun text(s: String): String = if (s == "-") "" else s
}
