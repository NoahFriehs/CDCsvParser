package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_alt
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_check
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_base
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_crypto_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_covered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_covered_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_enter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_flat
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_share
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_hint_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_not_held
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_on_day
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disposals
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_dividends
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_drill_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_free
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gains
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gift_basis
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_incomplete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_derivative
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_fund
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_share
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_kind_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_left_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_left_out_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_lending_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_losses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_moves
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_moves_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_net
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_netsale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered_unneeded
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered_unused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_missing_entry
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_missing_entry_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_rewards
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sale_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_gains
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_losses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_sale_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_securities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_securities_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_skipped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_spec_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_mixed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_owed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_uncovered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_withheld
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The tap that opens the rows behind a figure ([ref] = the core's key, [label] names them); null = it has none. */
internal typealias OpenRows = (ref: String, label: String) -> (() -> Unit)?

/** One quiet line; the full text opens on a tap. */
@Composable
internal fun TaxDisclaimer() {
    var disclaimerOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { disclaimerOpen = !disclaimerOpen }
            .a11yTarget(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                stringResource(Res.string.tax_disclaimer_short),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            Icon(
                if (disclaimerOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (disclaimerOpen) {
            Text(
                stringResource(Res.string.tax_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, start = 26.dp),
            )
        }
    }
}

/** What the year's figures rest on: missing prices, rows left out, moves and unmatched deposits. */
@Composable
internal fun TaxYearNotes(o: TaxLines.Overview, shown: Int, open: OpenRows) {
    val missingInYear = o.incomplete[shown]
    if (missingInYear != null) {
        TaxNote(
            pluralStringResource(Res.plurals.tax_incomplete, missingInYear, missingInYear),
            onClick = open("NOPRICE:$shown", stringResource(Res.string.tax_check)) ?: open("NOPRICE", stringResource(Res.string.tax_check)),
        )
    }
    o.leftOut[shown]?.let { n ->
        TaxNote(
            pluralStringResource(Res.plurals.tax_left_out, n, n),
            onClick = open("LEFTOUT:$shown", stringResource(Res.string.tax_left_out_label, shown)),
        )
    }
    // Moves between the user's wallets keep their lots; a deposit with no
    // matching withdrawal is valued on arrival - both say so, with their rows.
    o.rows["MOVE:$shown"]?.size?.takeIf { it > 0 }?.let { n ->
        TaxNote(
            pluralStringResource(Res.plurals.tax_moves, n, n),
            onClick = open("MOVE:$shown", stringResource(Res.string.tax_moves_label, shown)),
        )
    }
    o.unpairedIn[shown]?.let { n ->
        TaxNote(
            pluralStringResource(Res.plurals.tax_unpaired_in, n, n),
            onClick = open("UNPAIREDIN:$shown", stringResource(Res.string.tax_unpaired_label, shown)),
        )
    }
}

/** Income that is paid in and taxed elsewhere. */
@Composable
internal fun OtherIncomeCard(o: TaxLines.Overview, shown: Int, open: OpenRows) {
    o.otherIncome[shown]?.let { eurValue ->
        TaxCard(stringResource(Res.string.tax_other_income_title, shown)) {
            TaxRow(
                stringResource(Res.string.tax_other_income),
                eur(eurValue),
                onClick = open("PAIDIN:$shown", stringResource(Res.string.tax_other_income_label, shown)),
            )
            Text(
                stringResource(Res.string.tax_other_income_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The year's crypto figures, the choice of the lots sold first and the sales. */
@Composable
internal fun CryptoYearCards(
    o: TaxLines.Overview,
    shown: Int,
    missingInYear: Int?,
    neuFirstYears: Set<Int>,
    onNeuFirst: (Boolean) -> Unit,
    open: OpenRows,
) {
    o.years.firstOrNull { it.year == shown }?.let { year ->
        val sells = "SELL:$shown"
        val salesLabel = stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_crypto))
        TaxCard(stringResource(Res.string.tax_crypto_year, shown)) {
            TaxRow(stringResource(Res.string.tax_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
            TaxRow(stringResource(Res.string.tax_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
            TaxRow(stringResource(Res.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
            TaxRow(stringResource(Res.string.tax_estimate), estimate(year.estimateEur, missingInYear), muted = missingInYear != null)
            TaxRow(stringResource(Res.string.tax_free), eur(year.taxFreeAltEur), onClick = open(sells, salesLabel))
            if (year.incomeEur != 0.0) {
                TaxRow(
                    stringResource(Res.string.tax_lending_income),
                    eur(year.incomeEur),
                    onClick = open(
                        "INCOME:$shown",
                        stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_lending_income)),
                    ),
                )
            }
            if (year.hasSpec) {
                TaxRow(stringResource(Res.string.tax_spec_row), eur(year.specNetEur), warn = year.specNetEur < 0.0, onClick = open(sells, salesLabel))
            }
            TaxRow(stringResource(Res.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
            TaxRow(
                stringResource(Res.string.tax_rewards),
                year.rewards.toString(),
                onClick = open(
                    "REWARD:$shown",
                    stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_rewards)),
                ),
            )
        }
        val sales = o.disposals.filter { it.date.year == shown }
        // Alt and Neu held together: which is sold is the taxpayer's
        // choice (from 1.3.2022); offered where it can change a sale.
        val neuFirst = shown in neuFirstYears
        if (shown >= TaxLines.NEU_FIRST_FROM_YEAR && (neuFirst || sales.any { it.alt })) {
            NeuFirstChoice(on = neuFirst, onChange = onNeuFirst)
        }
        if (sales.isNotEmpty()) {
            TaxCard(stringResource(Res.string.tax_sales)) {
                Stepped(sales, "SELL:$shown") { d ->
                    TaxRow(
                        stringResource(
                            Res.string.tax_sale_label,
                            DateFormats.day(d.date),
                            StringHelper.formatAmountToString(d.qty, 8, d.coin),
                            stringResource(saleTaxLabel(E1kvLines.saleTax(d))),
                        ),
                        eur(d.gainEur),
                        warn = d.gainEur < 0.0,
                        onClick = open(sells, salesLabel),
                    )
                }
            }
        }
    }
}

/** The year's securities figures and the sales. */
@Composable
internal fun SecuritiesYearCards(o: TaxLines.Overview, shown: Int, missingInYear: Int?, fundNames: Map<String, String>, open: OpenRows) {
    o.secYears.firstOrNull { it.year == shown }?.let { year ->
        val sells = "SSELL:$shown"
        val salesLabel = stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_securities))
        TaxCard(stringResource(Res.string.tax_securities_year, shown)) {
            TaxRow(stringResource(Res.string.tax_sec_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
            TaxRow(stringResource(Res.string.tax_sec_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
            TaxRow(
                stringResource(Res.string.tax_dividends),
                eur(year.dividendsEur),
                onClick = open(
                    "DIV:$shown",
                    stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_dividends)),
                ),
            )
            TaxRow(
                stringResource(Res.string.tax_interest),
                eur(year.interestEur),
                onClick = open(
                    "INT:$shown",
                    stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_interest)),
                ),
            )
            if (year.deemedEur != 0.0) TaxRow(stringResource(Res.string.tax_deemed_row), eur(year.deemedEur))
            TaxRow(stringResource(Res.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
            TaxRow(stringResource(Res.string.tax_sec_estimate), estimate(year.kestEur, missingInYear), muted = missingInYear != null)
            TaxRow(
                stringResource(Res.string.tax_withheld),
                eur(year.withheldEur),
                onClick = open(
                    "TAXPAID:$shown",
                    stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_withheld)),
                ),
            )
            TaxRow(stringResource(Res.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
            TaxNote(
                stringResource(
                    when (year.settlement) {
                        TaxLines.Settlement.WITHHELD -> Res.string.tax_status_withheld
                        TaxLines.Settlement.OWED -> Res.string.tax_status_owed
                        TaxLines.Settlement.MIXED -> Res.string.tax_status_mixed
                    },
                ),
            )
        }
        val sales = o.secDisposals.filter { it.date.year == shown }
        if (sales.isNotEmpty()) {
            TaxCard(stringResource(Res.string.tax_sec_sales)) {
                Stepped(sales, "SSELL:$shown") { d ->
                    TaxRow(
                        stringResource(
                            Res.string.tax_sec_sale_label,
                            DateFormats.day(d.date),
                            StringHelper.formatAmountToString(d.qty, 4, fundNames[d.isin]?.let { Securities.shortName(it, 28) } ?: d.isin),
                        ) + if (d.taxFree) " · " + stringResource(Res.string.tax_alt) else "",
                        eur(d.gainEur),
                        warn = d.gainEur < 0.0,
                        onClick = open(sells, salesLabel),
                    )
                }
            }
        }
    }
}

/** Crypto and securities assessed together. */
@Composable
internal fun CombinedYearCard(o: TaxLines.Overview, shown: Int, missingInYear: Int?) {
    // Both sides in one year: losses of one offset the other's gains
    // in the assessment, the cards above estimate each alone.
    val combined = o.combined[shown]
    if (combined != null && o.years.any { it.year == shown } && o.secYears.any { it.year == shown }) {
        TaxCard(stringResource(Res.string.tax_combined_title, shown)) {
            TaxRow(stringResource(Res.string.tax_combined_base), estimate(combined.baseEur, missingInYear), warn = combined.baseEur < 0.0)
            if (combined.interestEur != 0.0) TaxRow(stringResource(Res.string.tax_combined_interest), eur(combined.interestEur))
            TaxRow(stringResource(Res.string.tax_combined_estimate), estimate(combined.estimateEur, missingInYear), muted = missingInYear != null)
            TaxRow(stringResource(Res.string.tax_withheld), eur(combined.withheldEur))
            TaxNote(stringResource(Res.string.tax_combined_hint))
        }
    }
}

/** The funds' deemed distributions: entered, estimated or withheld. */
@Composable
internal fun DeemedFundsCard(o: TaxLines.Overview, shown: Int, fundNames: Map<String, String>, onEdit: (TaxLines.DeemedFund) -> Unit) {
    val funds = o.deemedFunds.filter { it.year == shown }
    if (funds.isNotEmpty()) {
        TaxCard(stringResource(Res.string.tax_deemed_title, shown)) {
            // A year the broker began to withhold in can hold funds of both sorts.
            val (atBroker, own) = funds.partition { it.covered || it.estimate != null }
            if (own.isNotEmpty()) TaxNote(stringResource(Res.string.tax_deemed_hint))
            if (atBroker.isNotEmpty()) TaxNote(stringResource(Res.string.tax_deemed_hint_withheld))
            funds.forEach { f ->
                val estimate = f.estimate
                val estimateEur = estimate?.eur
                val perShare = estimate?.perShare
                TaxRow(
                    fundNames[f.isin]?.let { "${Securities.shortName(it, 28)} (${f.isin})" } ?: f.isin,
                    when {
                        f.covered -> stringResource(Res.string.tax_deemed_covered_value)
                        estimateEur != null -> "~ " + eur(estimateEur)
                        else -> f.eur?.let(::eur) ?: stringResource(Res.string.tax_deemed_enter)
                    },
                    warn = f.eur == null && estimate?.eur == null && !f.covered,
                    muted = f.covered || f.notHeld || estimate?.eur != null,
                    onClick = { onEdit(f) },
                )
                when {
                    f.notHeld -> TaxNote(stringResource(Res.string.tax_deemed_not_held, dayText(f.day ?: LocalDate(f.year, 12, 31))))
                    f.day != null -> TaxNote(stringResource(Res.string.tax_deemed_on_day, dayText(f.day)))
                    f.covered -> TaxNote(stringResource(Res.string.tax_deemed_covered))
                    estimate?.method == TaxLines.EstimateMethod.SHARE && perShare != null ->
                        TaxNote(
                            stringResource(
                                Res.string.tax_deemed_estimate_share,
                                StringHelper.formatAmountToString(perShare, 3, "EUR", false),
                                estimate.sourceDay?.let(::dayText) ?: "-",
                            ),
                        )
                    estimate?.method == TaxLines.EstimateMethod.FLAT ->
                        TaxNote(stringResource(Res.string.tax_deemed_estimate_flat))
                    estimate?.method == TaxLines.EstimateMethod.NONE ->
                        TaxNote(stringResource(Res.string.tax_deemed_estimate_none))
                }
            }
        }
    }
}

/** What each security counts as: read off its name, a tap corrects it. */
@Composable
internal fun SecurityKindsCard(o: TaxLines.Overview, fundNames: Map<String, String>, onEdit: (TaxLines.SecurityKind) -> Unit) {
    if (o.securityKinds.isEmpty()) return
    TaxCard(stringResource(Res.string.tax_kind_title)) {
        TaxNote(stringResource(tapText(Res.string.tax_kind_hint, Res.string.tax_kind_hint_pc)))
        Stepped(o.securityKinds, "KINDS") { s ->
            TaxRow(
                fundNames[s.isin]?.let { "${Securities.shortName(it, 28)} (${s.isin})" } ?: s.isin,
                stringResource(kindLabel(s.kind)),
                muted = !s.entered,
                onClick = { onEdit(s) },
            )
        }
    }
}

internal fun kindLabel(kind: TaxLines.AssetKind): StringResource = when (kind) {
    TaxLines.AssetKind.SHARE -> Res.string.tax_kind_share
    TaxLines.AssetKind.FUND -> Res.string.tax_kind_fund
    TaxLines.AssetKind.DERIVATIVE -> Res.string.tax_kind_derivative
}

/** What the figures leave open, for both tabs: missing and entered prices, gifts without a cost, sales beyond the purchases. */
@Composable
internal fun CheckCard(
    data: TaxData?,
    open: OpenRows,
    onEditPrice: (Triple<String, String, LocalDate>) -> Unit,
) {
    val o = data?.overview ?: return
    val entered = data.taxPrices
    if (o.uncovered.isNotEmpty() || o.missingPrices.isNotEmpty() || o.skipped.isNotEmpty() ||
        o.deemedYears.isNotEmpty() || o.netSales.isNotEmpty() || entered.isNotEmpty() || o.giftBasis.isNotEmpty()
    ) {
        TaxCard(stringResource(Res.string.tax_check)) {
            val checkLabel = stringResource(Res.string.tax_check)
            o.giftBasis.forEach { gift ->
                val day = runCatching { LocalDate.parse(gift.substringAfter(' ')) }.getOrNull()
                TaxNote(stringResource(Res.string.tax_gift_basis, gift.substringBefore(' '), day?.let(::dayText) ?: gift.substringAfter(' ')))
            }
            o.deemedYears.forEach { year ->
                TaxNote(stringResource(Res.string.tax_deemed, year))
            }
            o.netSales.forEach { (year, count) ->
                TaxNote(pluralStringResource(Res.plurals.tax_netsale, count, year, count))
            }
            o.uncovered.forEach { (coin, qty) ->
                TaxNote(
                    stringResource(Res.string.tax_uncovered, StringHelper.formatAmountToString(qty, 8, coin)),
                    onClick = open("UNCOVERED:$coin", "$checkLabel · $coin"),
                )
            }
            if (o.missingPrices.isNotEmpty()) {
                TaxNote(
                    pluralStringResource(Res.plurals.tax_missing, o.missingPrices.size, o.missingPrices.size),
                    onClick = open("NOPRICE", checkLabel),
                )
                // Each missing price can be entered: the figures then use it instead of 0.
                val needs = data.needs
                Stepped(o.missingPrices.mapNotNull { TaxPriceLine.needOf(it, needs) }, "NOPRICE") { need ->
                    TaxNote(
                        stringResource(tapText(Res.string.tax_price_missing_entry, Res.string.tax_price_missing_entry_pc), need.second, dayText(need.third)),
                        onClick = { onEditPrice(need) },
                    )
                }
            }
            entered.forEach { (price, use) ->
                TaxNote(
                    stringResource(
                        when (use) {
                            PriceUse.USED -> Res.string.tax_price_entered
                            PriceUse.HISTORY -> Res.string.tax_price_entered_unused
                            PriceUse.NOT_NEEDED -> Res.string.tax_price_entered_unneeded
                        },
                        price.symbol,
                        dayText(price.day),
                        // Entered in EUR: shown in EUR, not the display currency.
                        StringHelper.formatAmountToString(price.eur, 8, "EUR"),
                    ),
                    onClick = { onEditPrice(Triple(price.kind, price.symbol, price.day)) },
                )
            }
            o.skipped.forEach { (kind, count) ->
                TaxNote(
                    pluralStringResource(Res.plurals.tax_skipped, count, count, kind),
                    onClick = open("SKIPPED:$kind", "$checkLabel · $kind"),
                )
            }
        }
    }
}
