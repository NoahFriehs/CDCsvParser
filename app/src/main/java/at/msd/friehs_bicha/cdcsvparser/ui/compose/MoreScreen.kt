package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import at.msd.friehs_bicha.cdcsvparser.R

/** The More tab: the entries that are not part of the portfolio data. */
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
    onSettingsClick: () -> Unit,
    onAboutClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        MoreEntry(painterResource(R.drawable.ic_upload_24), stringResource(R.string.history), onHistoryClick)
        if (isSignedIn) {
            HorizontalDivider()
            MoreEntry(
                rememberVectorPainter(Icons.Filled.Refresh),
                stringResource(R.string.load_latest_from_database),
                onLoadFromDbClick,
            )
        }
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.Filled.Notifications), stringResource(R.string.title_alerts), onAlertsClick)
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.Filled.Edit), stringResource(R.string.manual_title), onManualClick)
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.Filled.ShoppingCart), stringResource(R.string.spending_title), onSpendingClick)
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.Filled.DateRange), stringResource(R.string.wrapup_title), onWrapUpClick)
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.AutoMirrored.Filled.List), stringResource(R.string.tax_title), onTaxClick)
        HorizontalDivider()
        MoreEntry(painterResource(R.drawable.ic_settings_24), stringResource(R.string.settings), onSettingsClick)
        HorizontalDivider()
        MoreEntry(rememberVectorPainter(Icons.Filled.Info), stringResource(R.string.about_us), onAboutClick)
    }
}

@Composable
private fun MoreEntry(icon: Painter, label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
