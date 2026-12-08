package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R

/** The Holdings tab's inner tabs, in display order. */
enum class HoldingsSection { WALLETS, LOOK_THROUGH, ASSETS, LIABILITIES, WATCHLIST }

/**
 * The Holdings tab: the imported wallets and the user-maintained balance
 * sheet (non-financial assets, liabilities) and the watchlist, one
 * inner tab each.
 * The wallet list scrolls lazily on its own, so the sections are tabs,
 * not one long column.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoldingsScreen(selected: HoldingsSection, onSelected: (HoldingsSection) -> Unit, wallets: @Composable () -> Unit) {
    val labels = mapOf(
        HoldingsSection.WALLETS to stringResource(R.string.holdings_tab_wallets),
        HoldingsSection.LOOK_THROUGH to stringResource(R.string.holdings_tab_look_through),
        HoldingsSection.ASSETS to stringResource(R.string.holdings_tab_assets),
        HoldingsSection.LIABILITIES to stringResource(R.string.holdings_tab_liabilities),
        HoldingsSection.WATCHLIST to stringResource(R.string.holdings_tab_watchlist),
    )
    Column(modifier = Modifier.fillMaxSize()) {
        // Scrollable, so no label breaks mid-word on a phone.
        PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal, edgePadding = 8.dp) {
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
            wallets()
            return@Column
        }
        // Each section scrolls on its own and opens at its top.
        val scroll = remember(selected) { ScrollState(0) }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
        ) {
            when (selected) {
                HoldingsSection.LOOK_THROUGH -> LookThroughSection()
                HoldingsSection.ASSETS -> AssetsSection()
                HoldingsSection.WATCHLIST -> WatchlistSection()
                else -> LiabilitiesSection()
            }
        }
    }
}
