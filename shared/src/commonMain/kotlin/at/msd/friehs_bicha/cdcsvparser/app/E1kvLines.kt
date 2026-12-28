package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.Decimal
import at.msd.friehs_bicha.cdcsvparser.util.Fmt

/**
 * The core's E1kv placement (`coreQuery("E1KV;<prices>")`): per year the
 * Kennzahlen with their amounts and the notes. Also the export's text model
 * (the PDF table and the rows CSV), pure so the JVM tests pin it.
 */
object E1kvLines {

    data class Kz(val year: Int, val code: Int, val amountEur: Double, val ref: String?)

    data class Note(val year: Int, val code: String, val arg: String?) {
        /** An amount is incomplete, may be wrong or rests on an unsettled rule; a code nobody classified counts as one. */
        val isWarning: Boolean get() = code !in INFORMATION
    }

    data class Year(val year: Int, val kz: List<Kz>, val notes: List<Note>)

    /** The notes that only explain a settled figure. */
    private val INFORMATION = setOf(
        "NOFORM", "WITHHELD", "WHT_CAPPED", "CRYPTO_INCOME", "FREIGRENZE", "SPEC", "SPEC_FREI", "SPEC_LOSS", "OPT2022", "OPT2022ON",
        "WHT_LOSS", "LOSS_OFFSET", "OWN_PROOF",
    )

    /** The form order of the Kennzahlen this app fills. */
    val ORDER = listOf(862, 863, 981, 994, 891, 892, 982, 995, 895, 896, 897, 898, 936, 937, 171, 172, 173, 174, 175, 176, 860, 861, 899, 984, 998, E1_SPECULATION)

    /** The E1's speculation-income Kennzahl (2021 / 2022, point 20.2): its own block, not on the E1kv. */
    const val E1_SPECULATION = 801

    /** The sheet entry that turns on the 2022 option (Neu sold 1.1.-28.2.2022 at 27.5 %). */
    const val OPTION_2022_LINE = "TO;o2022;2022"
    const val OPTION_2022_KEY = "TOo2022"

    fun parse(lines: List<String>): Map<Int, Year> {
        val kz = mutableListOf<Kz>()
        val notes = mutableListOf<Note>()
        val dropped = DroppedLines("E1kvLines")
        for (line in lines) {
            val f = line.split(';')
            val year = f.getOrNull(1)?.toIntOrNull() ?: continue
            when (f[0]) {
                "KZ" -> if (dropped.fits("KZ", f.size >= 5)) {
                    val code = f[2].toIntOrNull() ?: continue
                    val amount = f[3].toDoubleOrNull() ?: continue
                    kz += Kz(year, code, amount, f[4].takeIf { it != "-" })
                }
                "KN" -> if (dropped.fits("KN", f.size >= 4)) notes += Note(year, f[2], f[3].takeIf { it != "-" })
            }
        }
        dropped.report()
        return (kz.map { it.year } + notes.map { it.year }).distinct().sortedDescending().associateWith { y ->
            Year(
                year = y,
                kz = kz.filter { it.year == y }.sortedBy { ORDER.indexOf(it.code).let { i -> if (i < 0) Int.MAX_VALUE else i } },
                notes = notes.filter { it.year == y }.sortedByDescending { it.isWarning },
            )
        }
    }

    /** The amount as FinanzOnline takes it: two decimals, a decimal comma, no grouping. */
    fun formAmount(v: Double): String = Fmt.fixed(v, 2).replace('.', ',')

    /** The foreign withholding tax entry of [year]: one per year, its id fixed by the year. */
    fun foreignTaxLine(year: Int, eur: Double): String =
        "QW;y$year;$year;" + Fmt.fixed(eur, 2)

    fun foreignTaxKey(year: Int): String = "QWy$year"

    /** The entered foreign withholding tax per year from the sheet's QW lines. */
    fun foreignTax(lines: List<String>): Map<Int, Double> = lines.mapNotNull { line ->
        val f = line.split(';')
        if (f.size != 4 || f[0] != "QW") return@mapNotNull null
        val year = f[2].toIntOrNull() ?: return@mapNotNull null
        val eur = f[3].toDoubleOrNull() ?: return@mapNotNull null
        year to eur
    }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }

    /** How a coin sale is taxed: the word the screen and the PDF put on it. */
    enum class SaleTax { TAXABLE, TAX_FREE, SPECULATION }

    fun saleTax(d: TaxLines.Disposal): SaleTax = when {
        d.alt -> SaleTax.TAX_FREE
        d.spec -> SaleTax.SPECULATION
        else -> SaleTax.TAXABLE
    }

    /** The notes that say an amount to declare may be missing: such a year is never "nothing to enter". */
    private val OPEN_AMOUNT_NOTES = setOf("NOFORM", "INCOMPLETE", "DEEMED", "LEFTOUT", "NETSALE")

    /** Nothing to enter: true only when the year is mapped and complete. */
    fun nothingToEnter(year: Year?): Boolean =
        year == null || year.kz.isEmpty() && year.notes.none { it.code in OPEN_AMOUNT_NOTES }

    /** The form has no place for this year's amounts here. */
    fun unmapped(year: Year?): Boolean = year?.notes.orEmpty().any { it.code == "NOFORM" }

    /** One printed line of the report: a heading, a label/value row, or plain text. */
    sealed interface ReportLine {
        data class Heading(val text: String) : ReportLine
        data class Row(val label: String, val value: String) : ReportLine
        data class Text(val text: String) : ReportLine
    }

    /** [text] as lines of at most [width] characters, broken between words. */
    fun wrap(text: String, width: Int): List<String> {
        val out = mutableListOf<String>()
        var line = StringBuilder()
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + word.length > width) {
                out += line.toString()
                line = StringBuilder()
            }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) out += line.toString()
        return out
    }

    /** Splits [lines] into pages of at most [perPage] lines; a heading never ends a page. */
    fun paginate(lines: List<ReportLine>, perPage: Int): List<List<ReportLine>> {
        require(perPage >= 2)
        val pages = mutableListOf<List<ReportLine>>()
        var page = mutableListOf<ReportLine>()
        for (line in lines) {
            val full = page.size >= perPage || (line is ReportLine.Heading && page.size >= perPage - 1)
            if (full && page.isNotEmpty()) {
                pages += page
                page = mutableListOf()
            }
            page += line
        }
        if (page.isNotEmpty()) pages += page
        return pages
    }

    /** The rows CSV: the Kennzahlen, then every sale of the year behind them. */
    fun rowsCsv(
        year: Year,
        cryptoSales: List<TaxLines.Disposal>,
        securitySales: List<TaxLines.SecDisposal>,
    ): String = buildString {
        append("section;kennzahl;date;asset;quantity;proceeds_eur;basis_eur;gain_eur;amount_eur\n")
        year.kz.forEach { append("kennzahl;${it.code};;;;;;;${plain(it.amountEur)}\n") }
        cryptoSales.filter { it.date.year == year.year }.forEach { d ->
            val code = when {
                d.alt -> ""
                d.spec -> E1_SPECULATION.toString()
                d.gainEur >= 0 -> if (d.withheld) "173" else "174"
                else -> if (d.withheld) "175" else "176"
            }
            append("crypto_sale;$code;${d.date};${d.coin};${plain(d.qty)};${plain(d.proceedsEur)};${plain(d.basisEur)};${plain(d.gainEur)};\n")
        }
        securitySales.filter { it.date.year == year.year }.forEach { d ->
            // Bought before the tax on gains: in no total, so not to be summed with the taxed rows.
            val section = if (d.taxFree) "security_sale_taxfree" else "security_sale"
            append("$section;${d.kennzahl ?: ""};${d.date};${d.isin};${plain(d.qty)};${plain(d.proceedsEur)};${plain(d.basisEur)};${plain(d.gainEur)};\n")
        }
    }

    private fun plain(v: Double): String = Decimal.trimmed(v)
}
