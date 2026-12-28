package at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.Dp
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AssetAvatar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.StaggeredListAppear
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.openRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcScrollBar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberListSettleStart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.tabular
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendDownColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendUpColor
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_transaction_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_credit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_debit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_generic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_type_purchase
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import org.jetbrains.compose.resources.stringResource

/**
 * The grouped transaction list every screen with transactions shows: month
 * headers over their rows. It renders the rows it is given.
 */

/** Grouped item model, same semantics as the old adapter (month headers + rows). */
sealed interface TransactionListItem {
    data class MonthHeader(val month: String) : TransactionListItem
    data class RowItem(val row: TransactionRow) : TransactionListItem
}

/** Groups the flat (date-descending) rows under their month headers. */
fun groupTransactionItems(rows: List<TransactionRow>): List<TransactionListItem> {
    val grouped = ArrayList<TransactionListItem>(rows.size)
    var lastMonth: String? = null
    for (row in rows) {
        if (row.monthKey != lastMonth) {
            grouped.add(TransactionListItem.MonthHeader(row.monthKey))
            lastMonth = row.monthKey
        }
        grouped.add(TransactionListItem.RowItem(row))
    }
    return grouped
}

@Composable
fun TransactionList(
    rows: List<TransactionRow>,
    onRowClick: (id: Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Items above the rows that scroll away with them (a screen's summary). */
    header: (LazyListScope.() -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    /** Month headers; off when the rows are not in date order. */
    byMonth: Boolean = true,
    /** Room after the last row (a floating button would lie on its amount). */
    bottomRoom: Dp = 0.dp,
) {
    val items = remember(rows, byMonth) {
        if (byMonth) groupTransactionItems(rows) else rows.map { TransactionListItem.RowItem(it) }
    }
    // MOD 2.6: rows stagger in during the initial settle only.
    val settleStartedAt = rememberListSettleStart()
    LazyColumn(
        modifier = modifier.pcScrollBar(state),
        state = state,
        contentPadding = PaddingValues(bottom = bottomRoom),
    ) {
        header?.invoke(this)
        // Month headers stick to the top while their rows scroll under them.
        items.forEachIndexed { index, item ->
            when (item) {
                is TransactionListItem.MonthHeader -> stickyHeader(key = "m:$index", contentType = "month") {
                    MonthHeaderRow(item.month)
                }
                is TransactionListItem.RowItem -> item(key = item.row.id, contentType = "row") {
                    StaggeredListAppear(index, settleStartedAt) {
                        TransactionRowView(item.row) { onRowClick(item.row.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthHeaderRow(month: String) {
    // Opaque: rows scroll under the stuck header.
    Text(
        text = month,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = ROW_INSET, end = ROW_INSET, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun TransactionRowView(row: TransactionRow, onClick: () -> Unit) {
    // One a11y node per row: the type icon, texts and amounts merge into a
    // single clean description (description + date + the leading figure,
    // a coin row's EUR value after it).
    // The kind leads (what happened); the export's description and the time follow.
    val own = Privacy.maskFigures(row.description)
    val description = own.ifEmpty { row.fallbackDescription() }
    val kind = row.kindLabel?.let { stringResource(it) }
    val title = kind ?: description
    val subtitle = if (kind != null && own.isNotEmpty()) "$own · ${row.date}" else row.date
    val rowA11y = (kind?.let { "$it, " } ?: "") + stringResource(
        Res.string.a11y_transaction_row,
        description,
        row.date,
        if (row.isCash) row.nativeAmount else listOfNotNull(row.assetAmount, row.nativeAmount.takeIf { it != UNKNOWN_VALUE }).joinToString(", "),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .openRow(row.id)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = rowA11y },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ROW_INSET),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The asset's own colour (the same as in the wallet list); the title names the kind.
            AssetAvatar(symbol = row.currency)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 12.dp),
            ) {
                CutText(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                )
                CutText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // The moved amount leads (what changed hands); its EUR value
            // follows. A cash row's amount is its value: shown once.
            val mainSigned = if (row.isCash) row.nativeSigned else row.tokenSigned
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.rowValue()) {
                Text(
                    text = if (row.isCash) row.nativeAmount else row.assetAmount,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = when {
                        mainSigned > 0 ->
                            trendUpColor()
                        mainSigned < 0 ->
                            trendDownColor()
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!row.isCash) {
                    Text(
                        text = row.nativeAmount,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = ROW_INSET + 52.dp, end = ROW_INSET, top = 10.dp),
        )
    }
}

/** The rows' side inset: the same as the Holdings list (its 16 dp list padding + 12 dp row padding). */
private val ROW_INSET = 28.dp

// the visible fallback labels used to be hardcoded
// English literals (a de device showed "Credit"/"Debit"/...).
@Composable
private fun TransactionRow.fallbackDescription(): String = when (icon) {
    TransactionIcon.CREDIT -> stringResource(Res.string.transaction_type_credit)
    TransactionIcon.DEBIT -> stringResource(Res.string.transaction_type_debit)
    TransactionIcon.PURCHASE -> stringResource(Res.string.transaction_type_purchase)
    TransactionIcon.OTHER -> stringResource(Res.string.transaction_type_generic)
}
