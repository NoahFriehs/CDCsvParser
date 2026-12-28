package at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_copy_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_hash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_depot
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_description
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_edit_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_hash_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_hash_copy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_value_eur
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AssetAvatar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SpatialReveal
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.showNow
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberClipboard
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * One transaction: a header (avatar, kind, the signed amount) and the facts
 * as label / value lines. A fact that is not known is left out, never
 * shown as 0.
 */
@Composable
fun TransactionDetailScreen(
    type: String,
    date: String,
    description: String,
    amount: String,
    toAmount: String?,
    /** What [toAmount] was: received or given. */
    toLabel: String,
    txHash: String?,
    /** The asset symbol (the avatar). */
    currency: String = "",
    /** The EUR value from the export; null = none. */
    valueEur: String? = null,
    /** Where the money or asset sits; null = not known. */
    depot: String? = null,
    /** The file or source the row came from; null = not known. */
    file: String? = null,
    /** A manual row: opens the manual transactions to edit it; null = not manual. */
    onEditManual: (() -> Unit)? = null,
    /** An incoming transfer: who sent it (own wallet, gift, payment); null = not one. */
    received: (@Composable () -> Unit)? = null,
) {
    val copy = rememberClipboard()
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.tx_hash_copied)
    // Overview -> drill-down: the header springs in with the spatial
    // reveal (static under reduce motion).
    SpatialReveal {
        // Explicit scheme roles: this screen has no Scaffold/Surface, and
        // M3's MaterialTheme does NOT provide LocalContentColor, so bare
        // Text defaults to the platform black (unreadable in dark mode).
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pcVerticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssetAvatar(symbol = currency)
                Column(modifier = Modifier.padding(start = 16.dp)) {
                    Text(type, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(amount, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            Spacer(Modifier.height(8.dp))
            DetailLine(stringResource(Res.string.tx_value_eur), valueEur)
            DetailLine(stringResource(Res.string.tx_date), date.ifEmpty { null })
            DetailLine(stringResource(Res.string.tx_description), description.ifEmpty { null })
            DetailLine(toLabel, toAmount)
            DetailLine(stringResource(Res.string.tx_depot), depot)
            DetailLine(stringResource(Res.string.tx_file), file)
            if (!txHash.isNullOrBlank()) {
                DetailLine(
                    label = stringResource(Res.string.transaction_hash),
                    value = txHash,
                    trailing = {
                        HintIconButton(
                            stringResource(Res.string.tx_hash_copy),
                            onClick = {
                                if (copy("hash", txHash)) scope.launch { snackbar?.showNow(copied) }
                            },
                        ) {
                            Icon(painterResource(Res.drawable.ic_copy_24), contentDescription = stringResource(Res.string.tx_hash_copy))
                        }
                    },
                )
            }
            received?.invoke()
            if (onEditManual != null) {
                OutlinedButton(
                    onClick = onEditManual,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp).a11yTarget(),
                ) {
                    Text(stringResource(Res.string.tx_edit_manual))
                }
            }
        }
    }
}

/** A label over its value; nothing for an unknown value. */
@Composable
private fun DetailLine(label: String, value: String?, trailing: (@Composable () -> Unit)? = null) {
    if (value == null) return
    ListItem(
        overlineContent = { Text(label) },
        headlineContent = { CutText(value, maxLines = 4) },
        trailingContent = trailing,
    )
}
