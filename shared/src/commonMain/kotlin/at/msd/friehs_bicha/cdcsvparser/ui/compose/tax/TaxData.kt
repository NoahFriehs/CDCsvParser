package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.app.fxRatesFor
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_e1_heading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_created
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_alt
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_check
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gift_basis
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_neu
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_skipped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_spec
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_uncovered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_in
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** The overview, its E1kv placement and the entered foreign withholding tax per year. */
/** An entered price: in use, overruled by the history, or asked for by no row. */
internal enum class PriceUse { USED, HISTORY, NOT_NEEDED }

internal class TaxData(
    val overview: TaxLines.Overview,
    val e1kv: Map<Int, E1kvLines.Year>,
    val foreignTax: Map<Int, Double>,
    /** The entered prices and whether the figures use them. */
    val taxPrices: List<Pair<TaxPriceLine, PriceUse>> = emptyList(),
    /** The tax pass's needs (`PX;<coin>;<day>` / `FX;<cur>;<day>`). */
    val needs: Set<String> = emptySet(),
    /** The years whose sales take Neu lots before Alt ones (the taxpayer's choice). */
    val neuFirstYears: Set<Int> = emptySet(),
)

/** The year's E1kv as printed lines: the Kennzahlen, the notes, what to check, the year's sales. */
internal suspend fun e1kvReport(year: Int, data: E1kvLines.Year?, o: TaxLines.Overview): List<E1kvLines.ReportLine> {
    val lines = mutableListOf<E1kvLines.ReportLine>()
    fun paragraph(text: String) = E1kvLines.wrap(text, 95).forEach { lines += E1kvLines.ReportLine.Text(it) }
    lines += E1kvLines.ReportLine.Heading(getString(Res.string.e1kv_pdf_title, year))
    paragraph(getString(Res.string.e1kv_hint))
    lines += E1kvLines.ReportLine.Text(getString(Res.string.e1kv_pdf_created, DateFormats.day(LocalDate.now())))
    val (e1Rows, kvRows) = data?.kz.orEmpty().partition { it.code == E1kvLines.E1_SPECULATION }
    kvRows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + getString(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    if (e1Rows.isNotEmpty()) lines += E1kvLines.ReportLine.Heading(getString(Res.string.e1kv_e1_heading))
    e1Rows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + getString(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    data?.notes.orEmpty().forEach { note ->
        noteText(note, masked = false, { res, args -> getString(res, *args) }, { res, n -> getPluralString(res, n, n) })?.let(::paragraph)
    }
    val checks = TaxLines.filingChecks(o, year)
    if (checks.isNotEmpty()) {
        lines += E1kvLines.ReportLine.Heading(getString(Res.string.tax_check))
        checks.forEach { check ->
            paragraph(checkText(check, { res, args -> getString(res, *args) }, { res, n, args -> getPluralString(res, n, *args) }))
        }
    }
    val crypto = o.disposals.filter { it.date.year == year }
    val securities = o.secDisposals.filter { it.date.year == year }
    if (crypto.isNotEmpty() || securities.isNotEmpty()) {
        lines += E1kvLines.ReportLine.Heading(getString(Res.string.e1kv_pdf_sales, year))
        val taxed = E1kvLines.SaleTax.entries.associateWith { getString(saleTaxLabel(it)) }
        crypto.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                saleText(d.date, d.coin, StringHelper.formatAmountToString(d.qty, 8, "", false, respectPrivacy = false).trim(), d.proceedsEur, d.basisEur) +
                    "  ${taxed[E1kvLines.saleTax(d)]}",
                E1kvLines.formAmount(d.gainEur),
            )
        }
        securities.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                saleText(d.date, d.isin, StringHelper.formatAmountToString(d.qty, 4, "", false, respectPrivacy = false).trim(), d.proceedsEur, d.basisEur) +
                    if (d.taxFree) "  ${taxed[E1kvLines.SaleTax.TAX_FREE]}" else "",
                E1kvLines.formAmount(d.gainEur),
            )
        }
    }
    return lines
}

/** A printed sale: day, what, how much, (proceeds - basis). [localeTag] null = the device locale. */
internal fun saleText(date: LocalDate, asset: String, qty: String, proceedsEur: Double, basisEur: Double, localeTag: String? = null): String =
    "${DateFormats.day(date, localeTag)}  $asset $qty  (${E1kvLines.formAmount(proceedsEur)} - ${E1kvLines.formAmount(basisEur)})"

/** How a coin sale is taxed, as the sales lists and the PDF say it. */
internal fun saleTaxLabel(tax: E1kvLines.SaleTax): StringResource = when (tax) {
    E1kvLines.SaleTax.TAX_FREE -> Res.string.tax_alt
    E1kvLines.SaleTax.SPECULATION -> Res.string.tax_spec
    E1kvLines.SaleTax.TAXABLE -> Res.string.tax_neu
}

/** A check's text; inline, so the screen reads it in the composition and the PDF outside of it. */
internal inline fun checkText(
    check: TaxLines.Check,
    string: (StringResource, Array<Any>) -> String,
    plural: (PluralStringResource, Int, Array<Any>) -> String,
): String = when (check) {
    is TaxLines.Check.GiftBasis -> string(
        Res.string.tax_gift_basis,
        arrayOf(check.coin, runCatching { LocalDate.parse(check.day) }.getOrNull()?.let(::dayText) ?: check.day),
    )
    is TaxLines.Check.UnpairedIn -> plural(Res.plurals.tax_unpaired_in, check.count, arrayOf(check.count))
    is TaxLines.Check.Uncovered -> string(
        Res.string.tax_uncovered,
        arrayOf(StringHelper.formatAmountToString(check.qty, 8, check.coin, respectPrivacy = false)),
    )
    is TaxLines.Check.Skipped -> plural(Res.plurals.tax_skipped, check.count, arrayOf(check.count, check.kind))
}

/** A tax day as the user reads dates (the locale's medium style). */
internal fun dayText(day: LocalDate): String = DateFormats.day(day)

/** The coins the tax [needs] prices of from before their first known close -> the days of history to ask for. */
internal fun missingTaxHistory(needs: List<String>, coins: Map<String, List<Pair<Long, Double>>>): Map<String, Int> {
    val today = LocalDate.now().toEpochDays()
    return needs.filter { it.startsWith("PX;") }
        .mapNotNull { n ->
            val f = n.split(';').takeIf { it.size == 3 } ?: return@mapNotNull null
            runCatching { LocalDate.parse(f[2]).toEpochDays() }.getOrNull()?.let { f[1] to it }
        }
        .groupBy({ it.first }, { it.second })
        .mapNotNull { (coin, days) ->
            val oldest = days.min()
            val first = coins[coin]?.firstOrNull()?.first
            if (first == null || first > oldest) coin to (today - oldest + 1).toInt() else null
        }
        .toMap()
}

/** Asks the core what it needs, answers from the FX and coin histories, runs the overview. */
internal fun computeOverview(coins: Map<String, List<Pair<Long, Double>>>): TaxData {
    val needs = CoreService.query("TAXNEEDS")
    val fx = fxRatesFor(needs)
    // Coins whose history does not reach back far enough join the shared
    // pass; its publish re-runs this screen.
    missingTaxHistory(needs, coins).forEach { (coin, days) -> PriceHistoryPass.ensureAlso(coin, days) }
    val entered = CoreService.sheetLines(TaxPriceLine.KIND).mapNotNull(TaxPriceLine::parse)
    val spec = TaxLines.priceSpec(needs, fx, coins, manual = entered.associate { it.need to it.eur })
    return TaxData(
        overview = TaxLines.parse(CoreService.query("TAX;$spec")),
        e1kv = E1kvLines.parse(CoreService.query("E1KV;$spec")),
        foreignTax = E1kvLines.foreignTax(CoreService.sheetLines("QW")),
        taxPrices = entered.map {
            it to when {
                it.need !in needs -> PriceUse.NOT_NEEDED
                TaxLines.historyPrice(it.need, fx, coins) != null -> PriceUse.HISTORY
                else -> PriceUse.USED
            }
        },
        needs = needs.toSet(),
        neuFirstYears = TaxLines.neuFirstYears(CoreService.sheetLines("TO")),
    )
}
