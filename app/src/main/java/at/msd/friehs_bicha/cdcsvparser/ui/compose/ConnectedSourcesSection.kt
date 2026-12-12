package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.sync.ChainApi
import at.msd.friehs_bicha.cdcsvparser.sync.ChainSync
import at.msd.friehs_bicha.cdcsvparser.sync.ChainKeys
import at.msd.friehs_bicha.cdcsvparser.sync.SyncRunner
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID

/**
 * Settings → Connected sources: a Kraken account (a read-only API key) and
 * watch-only addresses (Bitcoin, Ethereum, Bitcoin Cash). Each syncs on
 * demand here and in the background price pass.
 */
@Composable
fun ConnectedSourcesSection() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    var revision by remember { mutableIntStateOf(0) }
    var sources by remember { mutableStateOf<List<SyncStore.Source>>(emptyList()) }
    var syncing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf<SyncStore.Kind?>(null) }
    LaunchedEffect(revision) { sources = withContext(Dispatchers.IO) { SyncStore.sources() } }

    fun sync(id: String?) {
        syncing = id ?: "*"
        scope.launch {
            withContext(Dispatchers.IO) { SyncRunner.syncAll(id) }
            syncing = null
            revision++
        }
    }

    Text(
        stringResource(R.string.sync_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        sources.forEach { s ->
            SourceCard(
                source = s,
                syncing = syncing == s.id || syncing == "*",
                onSync = { sync(s.id) },
                onRemove = {
                    scope.launch {
                        coreOrBusy {
                            // The rebuild first: a busy core leaves the source whole to remove again.
                            ImportDispatch.rebuildWithout(context, PreferenceHelper.getModelFiles(context), s.files)
                            SyncStore.remove(s.id)
                        }
                        revision++
                    }
                },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sources.none { it.kind == SyncStore.Kind.KRAKEN }) {
                OutlinedButton(onClick = { adding = SyncStore.Kind.KRAKEN }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.sync_add_kraken))
                }
            }
            OutlinedButton(onClick = { adding = SyncStore.Kind.BTC }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.sync_add_address))
            }
            if (sources.size > 1) {
                TextButton(onClick = { sync(null) }, enabled = syncing == null, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.sync_all))
                }
            }
        }
    }

    when (adding) {
        null -> Unit
        SyncStore.Kind.KRAKEN -> KrakenDialog(
            onDismiss = { adding = null },
            onSave = { key, secret ->
                adding = null
                scope.launch {
                    val id = "kraken"
                    withContext(Dispatchers.IO) {
                        SyncStore.saveKrakenKey(SyncStore.KrakenKey(key.trim(), secret.trim()))
                        SyncStore.add(SyncStore.Source(id, SyncStore.Kind.KRAKEN, "Kraken"))
                    }
                    revision++
                    sync(id)
                }
            },
        )
        else -> AddressDialog(
            onDismiss = { adding = null },
            onSave = { kind, label, address ->
                adding = null
                scope.launch {
                    val id = UUID.randomUUID().toString().take(8)
                    val stored = if (kind == SyncStore.Kind.BTC) ChainApi.btcKey(address) else address.trim()
                    withContext(Dispatchers.IO) { SyncStore.add(SyncStore.Source(id, kind, label, stored)) }
                    revision++
                    sync(id)
                }
            },
        )
    }
}

@Composable
private fun SourceCard(source: SyncStore.Source, syncing: Boolean, onSync: () -> Unit, onRemove: () -> Unit) {
    var confirmRemove by remember { mutableStateOf(false) }
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(source.label, style = MaterialTheme.typography.titleSmall)
            if (source.address.isNotEmpty()) {
                Text(
                    source.kind.name + " · " + source.address.take(14) + "…" + source.address.takeLast(6),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val status = when {
                syncing -> stringResource(R.string.sync_running)
                source.error != null -> stringResource(R.string.sync_failed, errorText(source.error))
                source.lastSyncMs > 0 -> pluralStringResource(
                    R.plurals.sync_status,
                    source.lastAdded,
                    DateFormats.dayTime(Date(source.lastSyncMs)),
                    source.lastAdded,
                )
                else -> stringResource(R.string.sync_never)
            }
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (source.error != null && !syncing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val partial = source.partial
            if (partial != null && source.error == null && !syncing) {
                Text(
                    stringResource(
                        if (partial == ChainSync.PARTIAL_ADDRESSES) R.string.sync_partial_addresses else R.string.sync_partial_listing,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row {
                TextButton(onClick = onSync, enabled = !syncing, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.sync_now))
                }
                TextButton(onClick = { confirmRemove = true }, enabled = !syncing, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.sync_remove))
                }
            }
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            text = { Text(stringResource(R.string.sync_remove_question, source.label)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text(stringResource(R.string.sync_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.tax_deemed_cancel)) } },
        )
    }
}

@Composable
private fun errorText(error: String): String = when (error) {
    "key" -> stringResource(R.string.sync_error_key)
    "network" -> stringResource(R.string.sync_error_network)
    "rate" -> stringResource(R.string.sync_error_rate)
    else -> error
}

@Composable
private fun KrakenDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var key by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    val valid = key.isNotBlank() && secret.isNotBlank() &&
        runCatching { java.util.Base64.getDecoder().decode(secret.trim()) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_add_kraken)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.sync_kraken_help), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text(stringResource(R.string.sync_kraken_key)) }, singleLine = true)
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = { Text(stringResource(R.string.sync_kraken_secret)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(key, secret) }, enabled = valid) { Text(stringResource(R.string.tax_deemed_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) } },
    )
}

@Composable
private fun AddressDialog(onDismiss: () -> Unit, onSave: (SyncStore.Kind, String, String) -> Unit) {
    var kind by remember { mutableStateOf(SyncStore.Kind.BTC) }
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    val valid = label.isNotBlank() && isValidAddress(kind, address)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sync_add_address)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(SyncStore.Kind.BTC to "Bitcoin", SyncStore.Kind.ETH to "Ethereum", SyncStore.Kind.BCH to "Bitcoin Cash")
                        .forEach { (k, name) -> FilterChip(selected = k == kind, onClick = { kind = k }, label = { Text(name) }) }
                }
                Text(
                    stringResource(
                        when (kind) {
                            SyncStore.Kind.ETH -> R.string.sync_address_help_eth
                            SyncStore.Kind.BCH -> R.string.sync_address_help_bch
                            else -> R.string.sync_address_help_btc
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text(stringResource(R.string.sync_label)) }, singleLine = true)
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.sync_address)) },
                    isError = address.isNotBlank() && !isValidAddress(kind, address),
                    singleLine = true,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(kind, label.trim(), address.trim()) }, enabled = valid) { Text(stringResource(R.string.tax_deemed_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) } },
    )
}

/** A plausible address or extended key of [kind] (checksums verified where the format has one). */
internal fun isValidAddress(kind: SyncStore.Kind, text: String): Boolean {
    val a = text.trim()
    if (a.isEmpty()) return false
    return when (kind) {
        SyncStore.Kind.ETH -> Regex("^0x[0-9a-fA-F]{40}$").matches(a)
        SyncStore.Kind.BTC -> when {
            a.startsWith("xpub") || a.startsWith("ypub") || a.startsWith("zpub") -> runCatching { ChainKeys.parseExtended(a) }.isSuccess
            a.startsWith("bc1", ignoreCase = true) -> Regex("^bc1[02-9ac-hj-np-z]{11,71}$").matches(ChainApi.btcKey(a))
            else -> runCatching { ChainKeys.Base58.decodeChecked(a).size == 21 }.getOrDefault(false)
        }
        SyncStore.Kind.BCH -> when {
            a.startsWith("xpub") -> runCatching { ChainKeys.parseExtended(a, cashAddr = true) }.isSuccess
            a.startsWith("1") -> runCatching { ChainKeys.legacyToCashAddr(a) }.isSuccess
            else -> Regex("^(bitcoincash:)?[qp][02-9ac-hj-np-z]{41}$").matches(a.lowercase())
        }
        SyncStore.Kind.KRAKEN -> false
    }
}
