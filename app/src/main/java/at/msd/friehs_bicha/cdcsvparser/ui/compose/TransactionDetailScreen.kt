package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.to_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.transaction_hash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_description
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_edit_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_hash_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_hash_copy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_value_eur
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
    txHash: String?,
    /** The asset symbol (the avatar). */
    currency: String = "",
    /** The EUR value from the export; null = none. */
    valueEur: String? = null,
    /** A manual row: opens the manual transactions to edit it; null = not manual. */
    onEditManual: (() -> Unit)? = null,
    /** An incoming transfer: who sent it (own wallet, gift, payment); null = not one. */
    received: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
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
                .verticalScroll(rememberScrollState())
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
            DetailLine(stringResource(Res.string.to_amount), toAmount)
            if (!txHash.isNullOrBlank()) {
                DetailLine(
                    label = stringResource(Res.string.transaction_hash),
                    value = txHash,
                    trailing = {
                        IconButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("hash", txHash))
                                Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Icon(painterResource(R.drawable.ic_copy_24), contentDescription = stringResource(Res.string.tx_hash_copy))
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
        headlineContent = { Text(value, maxLines = 4, overflow = TextOverflow.Ellipsis) },
        trailingContent = trailing,
    )
}
