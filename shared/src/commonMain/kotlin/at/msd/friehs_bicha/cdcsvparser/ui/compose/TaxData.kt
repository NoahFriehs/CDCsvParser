package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.app.fxRatesFor
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_e1_heading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_created
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_pdf_title
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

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

/** The year's E1kv as printed lines: the Kennzahlen, the notes, the year's sales. */
@Composable
internal fun e1kvReport(year: Int, data: E1kvLines.Year?, o: TaxLines.Overview): List<E1kvLines.ReportLine> {
    val lines = mutableListOf<E1kvLines.ReportLine>()
    lines += E1kvLines.ReportLine.Heading(stringResource(Res.string.e1kv_pdf_title, year))
    E1kvLines.wrap(stringResource(Res.string.e1kv_hint), 95).forEach { lines += E1kvLines.ReportLine.Text(it) }
    lines += E1kvLines.ReportLine.Text(stringResource(Res.string.e1kv_pdf_created, LocalDate.now().toString()))
    val (e1Rows, kvRows) = data?.kz.orEmpty().partition { it.code == E1kvLines.E1_SPECULATION }
    kvRows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + stringResource(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    if (e1Rows.isNotEmpty()) lines += E1kvLines.ReportLine.Heading(stringResource(Res.string.e1kv_e1_heading))
    e1Rows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + stringResource(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    data?.notes.orEmpty().forEach { note ->
        noteText(note)?.let { text -> E1kvLines.wrap(text, 95).forEach { lines += E1kvLines.ReportLine.Text(it) } }
    }
    val crypto = o.disposals.filter { it.date.year == year }
    val securities = o.secDisposals.filter { it.date.year == year }
    if (crypto.isNotEmpty() || securities.isNotEmpty()) {
        lines += E1kvLines.ReportLine.Heading(stringResource(Res.string.e1kv_pdf_sales, year))
        crypto.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                "${d.date}  ${d.coin} ${StringHelper.formatAmountToString(d.qty, 8, "", false, respectPrivacy = false).trim()}" +
                    "  (${E1kvLines.formAmount(d.proceedsEur)} - ${E1kvLines.formAmount(d.basisEur)})",
                E1kvLines.formAmount(d.gainEur),
            )
        }
        securities.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                "${d.date}  ${d.isin} ${StringHelper.formatAmountToString(d.qty, 4, "", false, respectPrivacy = false).trim()}" +
                    "  (${E1kvLines.formAmount(d.proceedsEur)} - ${E1kvLines.formAmount(d.basisEur)})",
                E1kvLines.formAmount(d.gainEur),
            )
        }
    }
    return lines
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
