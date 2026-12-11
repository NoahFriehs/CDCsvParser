package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.OfflinePriceNote
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab


/**
 * Parse/overview screen (Compose). Metric cards + the chart panel
 * (selectable series + time frame, data from the core's daily ledger
 * series) drawn with MPAndroidChart via AndroidView (decision #4 - a custom
 * Compose chart only if everything works). All state collection stays in
 * the overview destination, which pushes plain values down.
 */
@Composable
fun ParseScreen(
    isParsing: Boolean,
    /**
     * Typed parse cards (null = not posted yet). The card shape
     * (`assets == null` = no crypto) renders only the money-spent card;
     * the standard shape renders the 2x2. The transport tokens "no
     * internet connection" and "prices loading" arrive in the fields and
     * are re-mapped to friendly strings ([displayValue]).
     */
    data: ParseData?,
    /** P/L value rendered in this color (already resolved for the sign). */
    profitLossColor: Color,
    /** Attribution footer stays up unless the core explicitly hid it (no crypto). */
    attributionVisible: Boolean,
    /** Raw "series;YYYY-MM-DD;value" daily lines from the core (all 4 series). */
    dailySeries: List<String>,
    /** Raw "CUR;YYYY-MM-DD;balance;bonus" per-wallet daily lines: the
     *  basis for historical (point-in-time) pricing of the stock series. */
    walletSeries: List<String>,
    uncostedSeries: List<String> = emptyList(),
    /** ISIN -> fund name: the chart's wallet chips show the name. */
    walletNames: Map<String, String> = emptyMap(),
    /** Fetched daily EUR price history per currency (may arrive in parts). */
    history: Map<String, PriceHistoryProvider.DailyPrices>,
    /** Refined intraday EUR points per currency (pass phase 3;
     *  empty until a pass has fetched them). */
    intraday: Map<String, IntradayHistory.IntradayData>,
    /** (done, total) of the history fetch pass, or null before it starts. */
    historyProgress: Pair<Int, Int>?,
    /** Live prices (the ones the cards use) - pin the bucket that contains
     *  today so its point equals the card total. */
    currentPrices: Map<String, Double>,
    /** The asset cards show the offline placeholder. */
    noInternet: Boolean,
    /** The money-spent card's scope-chip selection (a mixed wallet+card
     *  model only); null = no selection yet (the model's default scope).
     *  Owned by `OverviewViewModel` on purpose: a recreated screen re-reads
     *  it, so the selection survives navigation round-trips and theme toggles. */
    spendScope: SpendScope? = null,
    onSpendScopeChanged: (SpendScope) -> Unit = {},
    /** The chart panel's wallet scope (currency); null = the aggregate view.
     *  Owned by `OverviewViewModel` on purpose: a recreated screen re-reads
     *  it, so the selection survives navigation round-trips and theme toggles. */
    chartWalletScope: String? = null,
    onChartWalletScopeChanged: (String?) -> Unit = {},
    /**
     * How many history files the live model was built from (null = a
     * plain single import, the badge is hidden). Tap = the pre-checked
     * multi-select dialog (re-import the union, or edit it).
     */
    combinedFileCount: Int? = null,
    onCombinedBadgeClick: () -> Unit = {},
    /** Native currency → Crypto.com rows still in that currency (no EUR rate yet). */
    fxUnconverted: Map<String, Int> = emptyMap(),
    /** Content above the cards (the overview's net-worth hero). */
    header: @Composable () -> Unit = {},
    /** Content under the tiles (performance, top holdings, allocation, spending). */
    footer: @Composable () -> Unit = {},
    /** The core surface the chart frames read. */
    core: CoreSource = Core,
) {
    val context = LocalContext.current
    // Single header bar: the tab shell's top app bar carries the title and
    // the actions; a header row here would double it and leave a dead band
    // between the bar and the cards.
    val scrollState = rememberScrollState()
    ScrollToTopOnReselect(TopTab.OVERVIEW, scrollState)
    Scaffold { padding ->
        // 001: the content is only guaranteed to fit in portrait phone
        // height - in landscape / split / small windows it must scroll
        // instead of clipping the chart + buttons away forever.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            // MOD 2.6: the bar fades out when the parse settles.
            AnimatedVisibility(
                visible = isParsing,
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                // AnimatedVisibility stacks like a Box: the Column keeps
                // the rows (and the spacers) in sequence.
                Column {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(R.string.parsing_text),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            header()

            // MOD 2.6: the panel reveals after the data posts.
            AnimatedVisibility(
                visible = dailySeries.isNotEmpty(),
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    // The value chart right under the headline, as in a broker app.
                    ChartPanel(
                        dailySeries = dailySeries,
                        walletSeries = walletSeries,
                        uncostedSeries = uncostedSeries,
                        walletNames = walletNames,
                        history = history,
                        intraday = intraday,
                        historyProgress = historyProgress,
                        currentPrices = currentPrices,
                        noInternet = noInternet,
                        walletScope = chartWalletScope,
                        onWalletScopeChanged = onChartWalletScopeChanged,
                        core = core,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            // The combined-view badge: the one live model is a union of N
            // persisted history files - explainable after EVERY restart
            // (the fast start rehydrates that model from the v3 save), and
            // tapping it re-opens the multi-select dialog pre-checked.
            AnimatedVisibility(
                visible = combinedFileCount != null,
                enter = Motion.sectionEnter(),
                exit = Motion.sectionExit(),
            ) {
                Column {
                    val combinedCount = combinedFileCount ?: 0
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.combined_view_badge, combinedCount),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onCombinedBadgeClick)
                            .padding(vertical = 4.dp),
                    )
                }
            }

            // The money-spent card's scope chips (MIXED model only: both
            // scopes live in the model at once). The pure resolver maps
            // the posted scope texts to the chip's selection - including
            // the stale-selection fallback when the chip outlived a model
            // change. Single-scope models post one text each and render
            // no chips at all (nothing to disambiguate).
            val spend = remember(data, spendScope) {
                if (data == null) {
                    SpendCard.resolve(null, null, null, null)
                } else if (data.assets == null) {
                    // The card shape's moneySpent is the card-scope number.
                    SpendCard.resolve(null, data.moneySpent, null, null)
                } else {
                    SpendCard.resolve(
                        walletText = data.moneySpent,
                        cardText = data.cardMoneySpent,
                        blendedText = data.blendedMoneySpent,
                        requested = spendScope,
                    )
                }
            }

            if (spend.chipVisible) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpendScope.entries.forEach { scope ->
                        PanelChip(
                            selected = spend.scope == scope,
                            onClick = { onSpendScopeChanged(scope) },
                            label = stringResource(scope.labelRes),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (data != null && data.assets == null) {
                // Card/fiat scope: only "money spent" exists - the single
                // card replaces the crypto 2x2 (the attribution footer is
                // hidden by attributionVisible). It is the only number on
                // the view, so it gets the hero style.
                MetricCard(
                    modifier = Modifier.fillMaxWidth(),
                    iconRes = R.drawable.ic_spending_24,
                    tint = MaterialTheme.colorScheme.secondary,
                    label = stringResource(R.string.money_spent_label),
                    value = displayValue(context, spend.text),
                    valueStyle = HeroValueStyle,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // The hero card above carries the headline; the
                    // portfolio total sits level with its neighbours.
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.ic_savings_24,
                        tint = MaterialTheme.colorScheme.primary,
                        label = stringResource(R.string.assets_value_label),
                        value = displayValue(context, data?.assets),
                        subline = cashSubline(data),
                    )
                    // The scope chips (above) pick which ledger this
                    // number covers - the resolver resolved it to the
                    // posted text already (single-scope models: the plain
                    // wallet-scope number, exactly as before).
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.ic_spending_24,
                        tint = MaterialTheme.colorScheme.secondary,
                        // The wallet scope is what went into the portfolio; card payments are spending.
                        label = stringResource(
                            if (spend.scope == SpendScope.CARD) R.string.money_spent_label else R.string.invested_label,
                        ),
                        value = displayValue(context, spend.text),
                    )
                }
                Spacer(Modifier.height(8.dp))
                // A model without any reward drops the tile; P/L then spans the row.
                val showRewards = remember(dailySeries) { hasRewardActivity(dailySeries) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        iconRes = R.drawable.ic_trending_24,
                        tint = MaterialTheme.colorScheme.tertiary,
                        label = stringResource(R.string.profit_loss),
                        value = displayValue(context, data?.profitLoss),
                        valueColor = if (data?.profitLoss != null) profitLossColor else null,
                    )
                    if (showRewards) {
                        MetricCard(
                            modifier = Modifier.weight(1f),
                            iconRes = R.drawable.ic_rewards_24,
                            tint = MaterialTheme.colorScheme.tertiary,
                            label = stringResource(R.string.rewards_earned),
                            value = displayValue(context, data?.rewards),
                        )
                    }
                }
            }

            footer()

            // Offline valuation note (two stages): last cached prices
            // (with the age of the oldest entry) and/or the static
            // baseline table - null when online or fresh-only (the core
            // posts it alongside the cards).
            data?.offlinePriceNote?.let { note ->
                Spacer(Modifier.height(8.dp))
                OfflinePriceNoteText(note)
            }

            data?.unpricedSymbols?.takeIf { it.isNotEmpty() }?.let { symbols ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.unpriced_symbols_note, symbols.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            data?.baselineSymbols?.takeIf { it.isNotEmpty() }?.let { symbols ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.baseline_symbols_note, symbols.joinToString(", ")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            data?.transferEstimated?.takeIf { it > 0 }?.let { count ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = pluralStringResource(R.plurals.transfer_cost_estimated, count, count),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            data?.transferUnpriced?.takeIf { it > 0 }?.let { count ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = pluralStringResource(R.plurals.transfer_cost_unpriced, count, count),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (fxUnconverted.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = pluralStringResource(
                        R.plurals.fx_unconverted_note,
                        fxUnconverted.values.sum(),
                        fxUnconverted.values.sum(),
                        fxUnconverted.keys.sorted().joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Partial-import note: the hard parse budget cut the last
            // import short. A parser cut names the unprocessed row count;
            // a wallet-build cut (every row was read, the aggregation
            // stopped) gets the distinct wording - the tell is
            // unprocessedRows > 0. Stacks with the offline note and the
            // skip-note, each a different fact.
            data?.parseBudgetNote?.let { note ->
                Spacer(Modifier.height(8.dp))
                val noteText =
                    if (note.unprocessedRows > 0) {
                        stringResource(
                            R.string.parse_incomplete_rows,
                            note.budgetSeconds,
                            note.unprocessedRows,
                        )
                    } else {
                        stringResource(R.string.parse_incomplete_aggregation, note.budgetSeconds)
                    }
                Text(
                    text = noteText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Incomplete-history note: token wallets whose FINAL balance
            // is negative - their export is missing the early rows (e.g.
            // the first purchase), so the ledger reads negative. The
            // names + balances ride the SAME ParseData post as the other
            // notes; the row only exists for a non-empty set, so a
            // complete export changes nothing here.
            data?.incompleteHistory?.takeIf { it.isNotEmpty() }?.let { notes ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(
                        R.string.incomplete_history_note,
                        notes.joinToString(", ") { "${it.name} (${it.balanceText})" },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (attributionVisible) {
                Spacer(Modifier.height(32.dp))
                Text(
                    text = attributionAnnotatedString(context),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** The cash beside the asset value: the EUR part, then each foreign currency still without a rate. */
@Composable
private fun cashSubline(data: ParseData?): String? {
    if (data == null) return null
    val parts = listOfNotNull(data.cash?.let { stringResource(R.string.assets_value_cash, it) }) +
        data.cashNoRate.map { stringResource(R.string.assets_value_cash_no_rate, it) }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

internal fun displayValue(context: android.content.Context, raw: String?): String? {
    if (raw == null) return null
    return when (raw) {
        // Raw tokens the core posts into the map; localized here.
        "no internet connection" -> context.getString(R.string.no_internet_connection)
        "prices loading" -> context.getString(R.string.prices_loading)
        WalletAssets.PRICES_BUSY -> context.getString(R.string.prices_busy)
        else -> raw
    }
}

@Composable
internal fun MetricCard(
    modifier: Modifier = Modifier,
    iconRes: Int,
    tint: Color,
    label: String,
    value: String?,
    valueColor: Color? = null,
    /** Emphasized (hero) layer; the other metric cards keep the card one. */
    valueStyle: TextStyle = CardValueStyle,
    /** A small line under the value (e.g. the cash beside the asset value). */
    subline: String? = null,
) {
    Card(
        modifier = modifier,
        shape = CardCorners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The icon sits in a faint disc of its own tint: the color
                // codes the metric without a saturated block on the card.
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(tint.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        // The label text sits right next to the icon: a second
                        // description would double-announce it.
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            if (value != null) {
                Text(
                    text = value,
                    style = valueStyle,
                    color = valueColor ?: MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (subline != null) {
                Text(
                    text = subline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/** Compose Color -> ARGB int for the legacy (non-Compose) chart API. */
internal fun toArgbInt(c: Color): Int {
    fun channel(v: Float) = (v * 255f + 0.5f).toInt() and 0xFF
    return (-1 shl 24) or
        (channel(c.red) shl 16) or
        (channel(c.green) shl 8) or
        channel(c.blue)
}

/**
 * Builds the API-attribution text from the string resource, turning every
 * `<a href=...>` link into a real Compose URL annotation. The string shape
 * is under our control (values/strings.xml).
 */
internal fun attributionAnnotatedString(context: android.content.Context): AnnotatedString {
    val raw = context.getString(R.string.priceAttribution)
    val matches = Regex("<a href=\"([^\"]+)\">([^<]*)</a>").findAll(raw).toList()
    if (matches.isEmpty()) return AnnotatedString(raw)
    return buildAnnotatedString {
        var pos = 0
        for (m in matches) {
            append(raw.substring(pos, m.range.first))
            withLink(LinkAnnotation.Url(m.groupValues[1])) { append(m.groupValues[2]) }
            pos = m.range.last + 1
        }
        append(raw.substring(pos))
    }
}

/**
 * The offline valuation note (two stages): last cached prices with the age
 * of the oldest entry, and/or the static baseline table.
 */
@Composable
fun OfflinePriceNoteText(note: OfflinePriceNote, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        note.oldestAgeMinutes?.let { minutes ->
            // The note names the era of the cached data: hours once the
            // oldest entry is at least an hour old, minutes below that.
            Text(
                text = stringResource(
                    if (minutes >= 60) R.string.offline_cached_prices_hours
                    else R.string.offline_cached_prices_minutes,
                    if (minutes >= 60) minutes / 60 else minutes,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (note.usesStaticBaseline) {
            if (note.oldestAgeMinutes != null) Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.offline_static_baseline_prices),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
