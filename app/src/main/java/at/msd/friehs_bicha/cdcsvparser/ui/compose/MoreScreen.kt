package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab

/**
 * The More tab in three groups: Insights (reports over the data), Data
 * (what goes in: imports, hand entries, alerts) and App.
 */
@Composable
fun MoreScreen(
    isSignedIn: Boolean,
    onHistoryClick: () -> Unit,
    onLoadFromDbClick: () -> Unit,
    onAlertsClick: () -> Unit,
    onManualClick: () -> Unit,
    onSpendingClick: () -> Unit,
    onWrapUpClick: () -> Unit,
    onTaxClick: () -> Unit,
    onIncomeClick: () -> Unit,
    onAssistantClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAboutClick: () -> Unit,
) {
    val scrollState = rememberScrollState()
    ScrollToTopOnReselect(TopTab.MORE, scrollState)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
    ) {
        GroupHeader(R.string.more_group_insights)
        MoreEntry(
            rememberVectorPainter(Icons.Filled.ShoppingCart),
            stringResource(R.string.spending_title),
            stringResource(R.string.more_spending_hint),
            onSpendingClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.DateRange),
            stringResource(R.string.wrapup_title),
            stringResource(R.string.more_wrapup_hint),
            onWrapUpClick,
        )
        MoreEntry(
            painterResource(R.drawable.ic_savings_24),
            stringResource(R.string.income_title),
            stringResource(R.string.more_income_hint),
            onIncomeClick,
        )
        MoreEntry(
            painterResource(R.drawable.ic_receipt_24),
            stringResource(R.string.tax_title),
            stringResource(R.string.more_tax_hint),
            onTaxClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.Search),
            stringResource(R.string.assistant_title),
            stringResource(R.string.more_assistant_hint),
            onAssistantClick,
        )
        HorizontalDivider()
        GroupHeader(R.string.more_group_data)
        MoreEntry(
            painterResource(R.drawable.ic_upload_24),
            stringResource(R.string.history),
            stringResource(R.string.more_history_hint),
            onHistoryClick,
        )
        if (isSignedIn) {
            MoreEntry(
                rememberVectorPainter(Icons.Filled.Refresh),
                stringResource(R.string.load_latest_from_database),
                null,
                onLoadFromDbClick,
            )
        }
        MoreEntry(
            rememberVectorPainter(Icons.Filled.Edit),
            stringResource(R.string.manual_title),
            stringResource(R.string.more_manual_hint),
            onManualClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.Notifications),
            stringResource(R.string.title_alerts),
            stringResource(R.string.more_alerts_hint),
            onAlertsClick,
        )
        HorizontalDivider()
        GroupHeader(R.string.more_group_app)
        MoreEntry(painterResource(R.drawable.ic_settings_24), stringResource(R.string.settings), null, onSettingsClick)
        MoreEntry(rememberVectorPainter(Icons.Filled.Info), stringResource(R.string.about_us), null, onAboutClick)
    }
}

@Composable
private fun GroupHeader(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun MoreEntry(icon: Painter, label: String, supporting: String?, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = supporting?.let { { Text(it) } },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
