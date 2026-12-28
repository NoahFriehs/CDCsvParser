package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_look_through
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_wallets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_watchlist
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import org.jetbrains.compose.resources.stringResource

/** The Holdings tab's inner tabs, in display order: Positions, Allocation, Watchlist. */
enum class HoldingsSection { WALLETS, LOOK_THROUGH, WATCHLIST }

/**
 * The Holdings tab: the positions, their allocation and the watchlist, one
 * fixed tab each (the balance-sheet entries live on the Net worth screen).
 * The wallet list scrolls lazily on its own, so the sections are tabs,
 * not one long column.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldingsScreen(selected: HoldingsSection, onSelected: (HoldingsSection) -> Unit, wallets: @Composable () -> Unit) {
    val labels = mapOf(
        HoldingsSection.WALLETS to stringResource(Res.string.holdings_tab_wallets),
        HoldingsSection.LOOK_THROUGH to stringResource(Res.string.holdings_tab_look_through),
        HoldingsSection.WATCHLIST to stringResource(Res.string.holdings_tab_watchlist),
    )
    // A section leaves the composition with its tab: what it saves (sort order, dimension) is kept here.
    val saved = rememberSaveableStateHolder()
    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selected.ordinal) {
            HoldingsSection.entries.forEach { section ->
                Tab(
                    selected = selected == section,
                    onClick = { onSelected(section) },
                    text = { Text(labels.getValue(section), textAlign = TextAlign.Center) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.a11yTarget(),
                )
            }
        }
        if (selected == HoldingsSection.WALLETS) {
            saved.SaveableStateProvider(HoldingsSection.WALLETS.name) { wallets() }
            return@Column
        }
        // Each section scrolls on its own and opens at its top.
        val scroll = remember(selected) { ScrollState(0) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pcVerticalScroll(scroll)
                .padding(16.dp),
        ) {
            saved.SaveableStateProvider(selected.name) {
                when (selected) {
                    HoldingsSection.LOOK_THROUGH -> LookThroughSection()
                    else -> WatchlistSection()
                }
            }
        }
    }
}
