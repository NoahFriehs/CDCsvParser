package at.msd.friehs_bicha.cdcsvparser.assistant

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.abs

/**
 * The assistant's read-only tools: the catalogue the model sees and what
 * each tool returns - the core's own figures as compact text lines with a
 * legend. Nothing here writes. Pure (JVM-tested against a fake [ToolSource]).
 */
object AssistantTools {

    /** What the tools read; the app's implementation goes through the cpp-core thread. */
    interface ToolSource {
        val today: LocalDate
        fun query(q: String): List<String>
        fun netWorthLine(): String?
        fun wallets(): List<WalletRow>
        fun transactions(): List<TxRow>
        /** The tax / income price lines ([at.msd.friehs_bicha.cdcsvparser.app.TaxLines.priceSpec]). */
        fun priceSpec(): String
        /** The look-through's fund composition lines. */
        fun fundLines(): String

        /** The return of the investments since they are priced; null = not enough history. */
        fun returns(): ReturnsRow?

        /** The goals with the core's progress. */
        fun goals(): List<GoalRow>

        /** The FIRE tracker's lines (settings, target, coast number, projection). */
        fun fire(): List<String>
    }

    /** Fractions (0.1 = 10 %) over the time from [since] to today; null = cannot be told. */
    data class ReturnsRow(
        val since: LocalDate,
        val timeWeighted: Double?,
        val timeWeightedYearly: Double?,
        val moneyWeighted: Double?,
        val moneyWeightedYearly: Double?,
        /** Earlier days rest on estimated prices and are left out. */
        val laterThanFirstBuy: Boolean,
    )

    data class GoalRow(val label: String, val metric: String, val currentEur: Double, val targetEur: Double, val targetDate: LocalDate?)

    data class WalletRow(val symbol: String, val name: String?, val amount: Double, val valueEur: Double?, val investedEur: Double)

    data class TxRow(
        val id: Int,
        val date: LocalDate?,
        val type: String,
        val currency: String,
        val amount: Double,
        /** The row's EUR value, signed like [amount]; null = the export knows none. */
        val native: Double?,
        val description: String,
        /** The other side of a swap or a trade, signed like [amount]: what was given is negative. */
        val toCurrency: String? = null,
        val toAmount: Double? = null,
    )

    /** One tool's output: [label] names it under the answer, [content] is what the model got. */
    data class Output(val label: String, val content: String, val isError: Boolean = false)

    const val MAX_RESULT_CHARS = 4000
    const val MAX_TRANSACTIONS = 50

    private val monthArg = obj("month", "string", "Month as YYYY-MM")
    private val yearArg = obj("year", "integer", "Tax year, e.g. 2025")

    val catalogue: List<LlmWire.Tool> = listOf(
        tool("net_worth", "Current net worth: tracked assets (wallets incl. cash), other assets, liabilities.", schema()),
        tool("holdings", "Every wallet held now: symbol, name, amount, value and money invested in EUR. Bank accounts are not listed (net_worth counts them).", schema()),
        tool(
            "transactions",
            "Imported transactions (coins, funds, card and bank payments), newest first (max $MAX_TRANSACTIONS). Filters are optional.",
            schema(
                obj("asset", "string", "Currency, coin or ISIN, e.g. BTC"),
                obj("contains", "string", "Text in the description"),
                obj("from", "string", "First day YYYY-MM-DD"),
                obj("to", "string", "Last day YYYY-MM-DD"),
                obj("limit", "integer", "Rows, at most $MAX_TRANSACTIONS"),
            ),
        ),
        tool("spending", "Spending (card and bank) of one month by category, plus the top merchants.", schema(monthArg, required = listOf("month"))),
        tool(
            "spending_history",
            "Spending (card and bank) per month for every month with data; optionally one category token (e.g. GROCERIES).",
            schema(
                buildJsonObject {
                    put("name", "category")
                    put("type", "string")
                    put("description", "Category token; omit for all")
                    putJsonArray("enum") { SpendingLines.CATEGORIES.forEach { add(JsonPrimitive(it)) } }
                },
            ),
        ),
        tool("budgets", "The budgets of a month: limit, spent, percent.", schema(monthArg, required = listOf("month"))),
        tool("recurring", "Recurring payments (subscriptions, rent) detected in the spending.", schema()),
        tool("monthly_wrapup", "One month at a glance: spending, categories, investments, rewards, price moves.", schema(monthArg, required = listOf("month"))),
        tool("tax_year", "Austrian tax overview of a year: crypto and securities gains, dividends, interest, estimated tax.", schema(yearArg, required = listOf("year"))),
        tool("e1kv", "The E1kv form figures (Kennzahlen) of a tax year.", schema(yearArg, required = listOf("year"))),
        tool(
            "cash_flows",
            "Money in and out of the bank per month: income, spending, fees, cash, invested, moved to own accounts, saved. " +
                "Also salaries, where money was invested, and bank fees. Use it for savings and salary questions.",
            schema(obj("year", "integer", "Only this year; omit for the last 24 months")),
        ),
        tool("returns", "The investments' return since the first priced day: time-weighted and money-weighted (IRR), total and per year. Cash is not in it.", schema()),
        tool("goals", "The savings goals: target, current amount, percent reached.", schema()),
        tool("fire", "Financial independence (FIRE): the settings, the amount needed, progress, months left and a projection.", schema()),
        tool("income", "Dividends, distributions and interest: per month, per position, last 12 months and the next 12 months estimated.", schema()),
        tool(
            "look_through",
            "What the portfolio holds through its funds in one dimension.",
            schema(
                buildJsonObject {
                    put("name", "dimension")
                    put("type", "string")
                    putJsonArray("enum") { listOf("REGION", "COUNTRY", "SECTOR", "HOLDING").forEach { add(JsonPrimitive(it)) } }
                },
                required = listOf("dimension"),
            ),
        ),
    )

    fun names(): Set<String> = catalogue.map { it.name }.toSet()

    /** Runs [name] with [arguments] (a JSON object as text) against [source]; never throws. */
    fun run(name: String, arguments: String, source: ToolSource): Output {
        val args = LlmWire.argumentsObject(arguments)
        return try {
            val (label, content) = when (name) {
                "net_worth" -> "net worth" to netWorth(source)
                "holdings" -> "holdings" to holdings(source)
                "transactions" -> "transactions" to transactions(args, source)
                "spending" -> month(args).let { "spending ($it)" to spending(it, source) }
                "spending_history" -> "spending history" to spendingHistory(args.str("category"), source)
                "budgets" -> month(args).let { "budgets ($it)" to lines("BUD;id;category;limitEur;spentEur;percent;bankEur", source.query("BUDGETS;$it")) }
                "recurring" -> "recurring" to lines(
                    "REC;merchant;category;typicalEur;cadence;...",
                    source.query("RECURRING"),
                )
                "monthly_wrapup" -> month(args).let { "wrap-up ($it)" to lines(WRAPUP_LEGEND, source.query("WRAPUP;$it")) }
                "tax_year" -> year(args).let { "tax ($it)" to taxYear(it, source) }
                "e1kv" -> year(args).let { "E1kv ($it)" to e1kv(it, source) }
                "income" -> "income" to income(source)
                "cash_flows" -> optionalYear(args).let { "cash flows" + it?.let { y -> " ($y)" }.orEmpty() to cashFlows(it, source) }
                "returns" -> "returns" to returns(source)
                "goals" -> "goals" to goals(source)
                "fire" -> "FIRE" to fire(source)
                "look_through" -> args.str("dimension").orEmpty().uppercase().let { d ->
                    require(d in setOf("REGION", "COUNTRY", "SECTOR", "HOLDING")) { "dimension must be REGION, COUNTRY, SECTOR or HOLDING" }
                    "look-through (${d.lowercase()})" to lookThrough(d, source)
                }
                else -> return Output(name, "unknown tool $name", isError = true)
            }
            Output(label, cap(withoutIbans(content)))
        } catch (e: IllegalArgumentException) {
            Output(name, e.message ?: "bad arguments", isError = true)
        } catch (e: Exception) {
            Output(name, "failed: ${e::class.simpleName}", isError = true)
        }
    }

    // ---- the tools ----------------------------------------------------------

    private fun netWorth(source: ToolSource): String {
        val f = source.netWorthLine()?.split(';') ?: return "no data imported"
        if (f.size != 5) return "no data imported"
        // The core's fields carry up to six decimals: EUR goes out as cents.
        val (tracked, other, liabilities, net) = f.drop(1).map { it.toDoubleOrNull()?.let(::eur) ?: it }
        return "tracked assets (wallets incl. cash) $tracked EUR\nother assets $other EUR\nliabilities $liabilities EUR\nnet worth $net EUR"
    }

    private fun holdings(source: ToolSource): String {
        val rows = source.wallets().filter { it.amount != 0.0 }
        if (rows.isEmpty()) return "no holdings"
        return "symbol;name;amount;valueEur;investedEur\n" + rows.sortedByDescending { it.valueEur ?: 0.0 }.joinToString("\n") {
            listOf(it.symbol, it.name.orEmpty(), num(it.amount), it.valueEur?.let(::eur) ?: "no price", eur(it.investedEur)).joinToString(";")
        }
    }

    private fun transactions(args: JsonObject, source: ToolSource): String {
        val asset = args.str("asset")?.uppercase()
        val text = args.str("contains")?.lowercase()
        val from = args.str("from")?.let(::day)
        val to = args.str("to")?.let(::day)
        val limit = ((args["limit"] as? JsonPrimitive)?.intOrNull ?: MAX_TRANSACTIONS).coerceIn(1, MAX_TRANSACTIONS)
        val matches = source.transactions().filter { t ->
            (asset == null || t.currency.equals(asset, ignoreCase = true) || t.toCurrency.equals(asset, ignoreCase = true)) &&
                (text == null || t.description.lowercase().contains(text)) &&
                (from == null || (t.date != null && t.date >= from)) &&
                (to == null || (t.date != null && t.date <= to))
        }.sortedByDescending { it.date }
        if (matches.isEmpty()) return "no matching transactions"
        val shown = matches.take(limit)
        // The count first: a long result is cut at its end.
        val more = if (matches.size > shown.size) "(${matches.size - shown.size} more not shown)\n" else ""
        return more + "date;type;currency;amount;otherSideAmount;otherSideCurrency;valueEur;description\n" + shown.joinToString("\n") {
            listOf(
                it.date?.toString() ?: "-", it.type, it.currency, num(it.amount), it.toAmount?.let(::num).orEmpty(), it.toCurrency.orEmpty(),
                it.native?.let(::eur) ?: "unknown", it.description.replace('\n', ' '),
            ).joinToString(";")
        }
    }

    private fun spending(month: YearMonth, source: ToolSource): String {
        val categories = source.query("SPEND;$month")
        if (categories.isEmpty()) return "no spending in $month"
        val merchants = source.query("MERCHANTS;$month").take(10)
        return lines("CAT;category;eur;payments", categories) + "\n" + lines("MER;merchant;category;eur;payments;overridden", merchants)
    }

    private fun spendingHistory(category: String?, source: ToolSource): String {
        val arg = category?.uppercase() ?: "ALL"
        require(arg == "ALL" || arg in SpendingLines.CATEGORIES) { "category must be one of ${SpendingLines.CATEGORIES.joinToString()}" }
        return lines("HIS;month;eur (LIM;budget)", source.query("HISTORY;$arg"))
    }

    private fun taxYear(year: Int, source: ToolSource): String {
        val all = source.query("TAX;${source.priceSpec()}")
        val y = year.toString()
        val picked = all.filter { l ->
            val f = l.split(';')
            when (f[0]) {
                "TY", "TX", "TS", "TC", "TK", "TDF", "TDE", "TDC", "TOI" -> f.getOrNull(1) == y
                // A warning about another year must not read as one about this year.
                "TW" -> when (f.getOrNull(1)) {
                    in YEAR_WARNINGS -> f.getOrNull(2) == y
                    "NOPRICE" -> f.getOrNull(3)?.startsWith(y) == true
                    else -> true
                }
                else -> false
            }
        }
        if (picked.none { it.substringBefore(';') in setOf("TY", "TS", "TOI") }) {
            // A year with no events can still be incomplete or unpriced: its own warnings go along.
            val own = picked.filter { l ->
                val f = l.split(';')
                f[0] == "TW" && (f.getOrNull(1) in YEAR_WARNINGS || f.getOrNull(1) == "NOPRICE")
            }
            if (own.isEmpty()) return "no taxable events in $year"
            return "no taxable events in $year, but warnings for it\n" + lines(TAX_LEGEND, own)
        }
        return lines(TAX_LEGEND, picked)
    }

    private fun e1kv(year: Int, source: ToolSource): String {
        val picked = source.query("E1KV;${source.priceSpec()}").filter { it.split(';').getOrNull(1) == year.toString() }
        if (picked.isEmpty()) return "no E1kv figures for $year"
        return lines("KZ;year;kennzahl;amountEur;ref  KN;year;note;arg", picked)
    }

    private fun income(source: ToolSource): String {
        val picked = source.query("INCOME;${source.priceSpec()}").filter { !it.startsWith("II;") }
        if (picked.none { it.startsWith("IM;") }) return "no dividends, distributions or interest"
        // A long result is cut at its end: the totals and warnings lead, the months follow, the newest first.
        val (months, rest) = picked.partition { it.startsWith("IM;") }
        return lines(INCOME_LEGEND, rest.sortedBy { INCOME_ORDER.indexOf(it.substringBefore(';')) } + months.asReversed())
    }

    private fun cashFlows(year: Int?, source: ToolSource): String {
        val all = source.query("FLOWS").map { it to it.split(';') }
        val months = all.filter { (_, f) -> f[0] == "FM" && (year == null || f[1].startsWith("$year-")) }.map { it.first }
        if (months.isEmpty()) return if (year == null) "no bank or card data" else "no bank or card data in $year"
        val shown = if (year == null) months.takeLast(MAX_FLOW_MONTHS) else months
        fun total(field: Int) = eur(shown.filter { it.split(';').getOrNull(9) == "1" }.sumOf { it.split(';').getOrNull(field)?.toDoubleOrNull() ?: 0.0 })
        val sums = "sum of the months with bank data: income ${total(2)}, spend ${total(3)}, fees ${total(4)}, cash ${total(5)}, " +
            "invested ${total(6)}, saved ${total(8)} EUR"
        fun of(kind: String, max: Int) = all.filter { it.second[0] == kind }.take(max).map { it.first }
        // The partner key is an IBAN when the bank row has one: only the name goes out.
        val byAge = FlowLines.parse(all.map { it.first }).salariesByAge
        fun pay(kind: String, s: FlowLines.Salary) =
            listOf(kind, s.partner.replace(';', ','), s.payments, eur(s.last12mEur), eur(s.typicalEur), s.lastDay).joinToString(";")
        val salaries = (byAge.current.map { pay("FP", it) } + byAge.past.map { pay("FPAST", it) }).take(5)
        // An income partner can be a friend who paid a bill back: only the salary payers go out by name.
        val payers = all.filter { it.second[0] == "FP" }.mapNotNull { it.second.getOrNull(2) }.toSet()
        val where = all.filter { (_, f) -> f[0] == "FD" && (f.getOrNull(1) != "INCOME" || f.getOrNull(2) in payers) }.take(10).map { it.first }
        // The sums lead: a long result is cut at its end, and the model must not add up the months itself.
        return sums + "\n" + lines(FLOWS_LEGEND, shown.asReversed() + salaries + where + of("FE", 10))
    }

    private fun returns(source: ToolSource): String {
        val r = source.returns() ?: return "not enough priced history for a return"
        fun pct(v: Double?) = v?.let { Fmt.fixed(it * 100, 2) + " %" } ?: "unknown"
        return "since ${r.since}" + (if (r.laterThanFirstBuy) " (earlier days have no known prices)" else "") +
            "\ntime-weighted ${pct(r.timeWeighted)} in total, ${pct(r.timeWeightedYearly)} per year" +
            "\nmoney-weighted (IRR) ${pct(r.moneyWeighted)} in total, ${pct(r.moneyWeightedYearly)} per year"
    }

    private fun goals(source: ToolSource): String {
        val rows = source.goals()
        if (rows.isEmpty()) return "no goals set"
        return "label;measured by;currentEur;targetEur;percent;targetDate\n" + rows.joinToString("\n") {
            val percent = if (it.targetEur > 0) Fmt.fixed(it.currentEur / it.targetEur * 100, 1) else "-"
            listOf(it.label.replace(';', ','), it.metric, eur(it.currentEur), eur(it.targetEur), percent, it.targetDate?.toString() ?: "-").joinToString(";")
        }
    }

    private fun fire(source: ToolSource): String {
        // Every fifth year of the projection: the whole of it would fill the answer.
        val picked = source.fire().filter { l ->
            val f = l.split(';')
            f[0] in setOf("FI", "FN", "CO") || f[0] == "PJ" && (f.getOrNull(1)?.toIntOrNull() ?: 1) % 5 == 0
        }
        return if (picked.none { it.startsWith("FN;") }) "no FIRE figures" else lines(FIRE_LEGEND, picked)
    }

    private fun lookThrough(dimension: String, source: ToolSource): String =
        lines(
            "LTOT;eur  LU;heldWithoutAPrice (in no figure)  LF;isin;eur;source(MANUAL|FETCHED|NONE|DIRECT)  " +
                "LS;isin;percentTheSplitAddsUpTo (scaled to 100)  LT;key;eur;percent",
            // A long result is cut at its end: the total and what is missing lead.
            source.query("LOOKTHROUGH;$dimension;${source.fundLines()}").sortedBy { LOOK_ORDER.indexOf(it.substringBefore(';')) },
        )

    // ---- helpers ----------------------------------------------------------

    /** The tax warnings whose third field is their year. */
    private val YEAR_WARNINGS = setOf("DEEMED", "NETSALE", "INCOMPLETE", "OPT2022", "OPT2022ON", "OLDREWARD", "UNPAIREDIN", "LEFTOUT", "UNCOVEREDIN")

    private const val WRAPUP_LEGEND =
        "WSP;spent;payments;spentPreviousMonth  WCR;invested;rewardsEur;rewards  WMV;currency;balanceChange  (other lines: categories, budgets)"
    private const val TAX_LEGEND =
        "TC;year;base;interest;estimate;withheld (crypto and securities offset together: the year's tax figure when present)  " +
            "TY;year;gainsNeu;lossesNeu;taxFreeAlt;net;estimate;disposals;rewards;specGains;specLosses;lendingIncome " +
            "(crypto alone; spec* is taxed at the progressive rate and not in estimate)  " +
            "TX;year;gains;losses;income;withheld;gainsWithoutTaxRow (the part of TY with KESt withheld)  " +
            "TS;year;gains;losses;dividends;interest;net;kest;withheld;WITHHELD|OWED;disposals;deemed (securities alone)  " +
            "TOI;year;eur (coins received as payment: income at the progressive rate, in no estimate)  " +
            "TK;year;F|D;gains;losses;dividends;fundDistributions;interest;deemed;withheld;derivGains;derivLosses;netDividends (the TS figures split: D = tax withheld, F = to declare; " +
            "deriv* and netDividends are parts of gains, losses and dividends)  " +
            "TDF;year;isin;eur;day;NOTHELD (entered deemed distribution, - = missing; NOTHELD = not counted)  " +
            "TDE;year;isin;qty;estimate;SHARE|FLAT|NONE;perShare;day (an estimate, in NO total)  " +
            "TDC;year;isin;eur (entered but already covered: NOT counted)  " +
            "TW;code;subject;value (warnings: NOPRICE/INCOMPLETE = a price is missing and counts as 0, UNCOVERED / UNCOVEREDIN = sold without a known purchase, " +
            "DEEMED = deemed distribution missing, LEFTOUT = sales in no figure, SKIPPED = rows the rules do not cover)"
    private val INCOME_ORDER = listOf("IT", "IW", "IS", "IX")

    private val LOOK_ORDER = listOf("LTOT", "LU", "LF", "LS", "LT")

    private const val MAX_FLOW_MONTHS = 24
    private const val FLOWS_LEGEND =
        "FM;month;income;spend;fees;cash;invested;toOwnAccounts;saved;bankData (0 = no bank statement for the month: income and saved are unknown)  " +
            "FP;salaryPartner;paymentsInAllYears;eurInTheLast12Months;eurPerPayment;lastDay  " +
            "FPAST;formerSalaryPartner;paymentsInAllYears;eurInThe12MonthsBeforeLastDay;eurPerPayment;lastDay (pays no more)  FD;INVEST|INTERNAL|INCOME;where;eurInAllYears;rows;firstDay;lastDay  FE;year;bankFees;rows"
    private const val FIRE_LEGEND =
        "FI;safeWithdrawalPercent;expensesMonthly;savingsMonthly;returnPercent;volatility;birthYear;retireAge;inflation;pensionMonthly;pensionAge;endAge;savingUntil  " +
            "FN;investableEur;expensesYear;source;expenseMonths;neededEur;progress(0-1);savingsMonth;source;monthsLeft;month  " +
            "CO;age;retireAge;coastNumberEur;reached;monthlyNeeded  PJ;year;expected;p10;p50;p90;probability (today's euros)"

    private const val INCOME_LEGEND =
        "IM;month;gross;tax;net  IS;source;gross12m;grossAll;payments;cadence;lastDay;projected12m  " +
            "IT;gross12m;net12m;projected12m  IX;day;source;gross (expected)  IW;code;arg"

    private fun lines(legend: String, lines: List<String>): String =
        if (lines.isEmpty()) "no data" else "columns: $legend\n" + lines.joinToString("\n")

    /** An IBAN in one piece (an ISIN has 12 characters, an IBAN 15 or more), or printed in groups of four. */
    private val COMPACT_IBAN = Regex("""\b[A-Z]{2}\d{2}[A-Z0-9]{11,30}\b""", RegexOption.IGNORE_CASE)
    private val GROUPED_IBAN = Regex("""\b[A-Z]{2}\d{2}(?: [A-Z0-9]{4}){2,7}(?: [A-Z0-9]{1,3})?\b""")

    /** A bank's texts can hold account numbers, and no answer needs one. */
    private fun withoutIbans(text: String): String = text.replace(COMPACT_IBAN, "[IBAN]").replace(GROUPED_IBAN, "[IBAN]")

    internal fun cap(text: String): String =
        cutAtLine(text, MAX_RESULT_CHARS)

    /** At most [max] characters of [text], whole lines only: half a figure reads as another one. */
    internal fun cutAtLine(text: String, max: Int): String {
        if (text.length <= max) return text
        val kept = text.take(max).substringBeforeLast('\n', "")
        return kept + "\n(truncated: ${text.substring(kept.length).count { it == '\n' }} more lines)"
    }

    private fun month(args: JsonObject): YearMonth {
        val m = args.str("month") ?: throw IllegalArgumentException("month (YYYY-MM) is required")
        return runCatching { YearMonth.parse(m.trim()) }.getOrElse { throw IllegalArgumentException("month must be YYYY-MM") }
    }

    private fun optionalYear(args: JsonObject): Int? = if (args["year"].let { it == null || it is JsonNull }) null else year(args)

    private fun year(args: JsonObject): Int {
        val y = (args["year"] as? JsonPrimitive)?.contentOrNull?.trim()?.toIntOrNull()
            ?: throw IllegalArgumentException("year is required")
        require(y in 1990..2100) { "year out of range" }
        return y
    }

    private fun day(s: String): LocalDate =
        runCatching { LocalDate.parse(s.trim()) }.getOrElse { throw IllegalArgumentException("dates must be YYYY-MM-DD") }

    private fun num(v: Double): String = Fmt.fixed(v, 8).trimEnd('0').trimEnd('.')

    /** A EUR figure: cents, no trailing zeros ("134.33", "1150"). */
    private fun eur(v: Double): String =
        if (abs(v) < 0.005) "0" else Fmt.fixed(v, 2).trimEnd('0').trimEnd('.')

    /** "" = not given: some models fill every optional argument. */
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    private fun tool(name: String, description: String, schema: JsonObject) = LlmWire.Tool(name, description, schema)

    private fun obj(name: String, type: String, description: String): JsonObject = buildJsonObject {
        put("name", name)
        put("type", type)
        put("description", description)
    }

    /** A JSON schema of an object whose properties are [props] (each carries its "name"). */
    private fun schema(vararg props: JsonObject, required: List<String> = emptyList()): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            for (p in props) {
                val name = (p["name"] as JsonPrimitive).content
                put(name, JsonObject(p.filterKeys { it != "name" }))
            }
        }
        if (required.isNotEmpty()) putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
    }
}
