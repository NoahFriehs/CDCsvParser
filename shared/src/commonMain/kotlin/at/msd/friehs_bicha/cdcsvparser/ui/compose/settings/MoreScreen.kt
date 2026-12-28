package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_us
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_auto_awesome_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_folder_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_payments_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_receipt_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_savings_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_settings_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_swap_horiz_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.load_latest_from_database
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_assistant_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_cloud_load_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_cloud_load_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_flows_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_group_app
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_group_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_group_insights
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_history_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_income_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_manual_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_networth_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_spending_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_tax_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_wrapup_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spending_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The More tab in three groups: Insights (reports over the data), Data
 * (what goes in: imports, hand entries, the cloud backup) and App.
 */
@Composable
fun MoreScreen(
    isSignedIn: Boolean,
    onNetWorthClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onLoadFromDbClick: () -> Unit,
    onManualClick: () -> Unit,
    onSpendingClick: () -> Unit,
    onWrapUpClick: () -> Unit,
    onTaxClick: () -> Unit,
    onIncomeClick: () -> Unit,
    onFlowsClick: () -> Unit,
    onAssistantClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAboutClick: () -> Unit,
) {
    val scrollState = rememberScrollState()
    ScrollToTopOnReselect(TopTab.MORE, scrollState)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(scrollState),
    ) {
        GroupHeader(Res.string.more_group_insights)
        MoreEntry(
            painterResource(Res.drawable.ic_savings_24),
            stringResource(Res.string.networth_title),
            stringResource(Res.string.more_networth_hint),
            onNetWorthClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.ShoppingCart),
            stringResource(Res.string.spending_title),
            stringResource(Res.string.more_spending_hint),
            onSpendingClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.DateRange),
            stringResource(Res.string.wrapup_title),
            stringResource(Res.string.more_wrapup_hint),
            onWrapUpClick,
        )
        MoreEntry(
            painterResource(Res.drawable.ic_swap_horiz_24),
            stringResource(Res.string.flows_title),
            stringResource(Res.string.more_flows_hint),
            onFlowsClick,
        )
        MoreEntry(
            painterResource(Res.drawable.ic_payments_24),
            stringResource(Res.string.income_title),
            stringResource(Res.string.more_income_hint),
            onIncomeClick,
        )
        MoreEntry(
            painterResource(Res.drawable.ic_receipt_24),
            stringResource(Res.string.tax_title),
            stringResource(Res.string.more_tax_hint),
            onTaxClick,
        )
        MoreEntry(
            painterResource(Res.drawable.ic_auto_awesome_24),
            stringResource(Res.string.assistant_title),
            stringResource(Res.string.more_assistant_hint),
            onAssistantClick,
        )
        HorizontalDivider()
        GroupHeader(Res.string.more_group_data)
        MoreEntry(
            painterResource(Res.drawable.ic_folder_open_24),
            stringResource(Res.string.history),
            stringResource(Res.string.more_history_hint),
            onHistoryClick,
        )
        MoreEntry(
            rememberVectorPainter(Icons.Filled.Edit),
            stringResource(Res.string.manual_title),
            stringResource(Res.string.more_manual_hint),
            onManualClick,
        )
        var askCloudLoad by remember { mutableStateOf(false) }
        if (isSignedIn) {
            MoreEntry(
                rememberVectorPainter(Icons.Filled.Refresh),
                stringResource(Res.string.load_latest_from_database),
                stringResource(Res.string.more_cloud_load_hint),
                { askCloudLoad = true },
            )
            if (askCloudLoad) {
                ConfirmDialog(
                    title = stringResource(Res.string.load_latest_from_database),
                    text = stringResource(Res.string.more_cloud_load_question),
                    confirmLabel = stringResource(Res.string.ok),
                    onConfirm = onLoadFromDbClick,
                    onDismiss = { askCloudLoad = false },
                )
            }
        }
        HorizontalDivider()
        GroupHeader(Res.string.more_group_app)
        MoreEntry(painterResource(Res.drawable.ic_settings_24), stringResource(Res.string.settings), null, onSettingsClick)
        MoreEntry(rememberVectorPainter(Icons.Filled.Info), stringResource(Res.string.about_us), null, onAboutClick)
    }
}

@Composable
private fun GroupHeader(text: StringResource) {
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
