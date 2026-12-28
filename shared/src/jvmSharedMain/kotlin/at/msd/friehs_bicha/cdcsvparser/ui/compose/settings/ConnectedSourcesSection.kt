package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.util.deviceTimeZone
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.needs_kept_data
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_add_address
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_add_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_address
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_address_help_bch
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_address_help_btc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_address_help_eth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_already_connected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_partial_change
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_partial_unused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_pc_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_partial_backfill
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_reply
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_nonce
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_key_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_no_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_not_stored
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_kraken_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_network
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_error_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_kraken_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_kraken_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_kraken_secret
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_never
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_now
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_partial_addresses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_partial_listing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_remove
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_remove_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_running
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_status
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_save
import at.msd.friehs_bicha.cdcsvparser.sync.ChainApi
import at.msd.friehs_bicha.cdcsvparser.sync.ChainKeys
import at.msd.friehs_bicha.cdcsvparser.sync.ChainSync
import at.msd.friehs_bicha.cdcsvparser.sync.KrakenApi
import at.msd.friehs_bicha.cdcsvparser.sync.KrakenSync
import at.msd.friehs_bicha.cdcsvparser.sync.SyncRunner
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Settings → Connected sources: a Kraken account (a read-only API key) and
 * watch-only addresses (Bitcoin, Ethereum, Bitcoin Cash). Each syncs on
 * demand here and in the background price pass.
 */
@Composable
fun ConnectedSourcesSection() {
    val scope = rememberCoroutineScope()
    var revision by remember { mutableIntStateOf(0) }
    var sources by remember { mutableStateOf<List<SyncStore.Source>>(emptyList()) }
    // From the runner: a sync outlives this page, and the worker starts its own.
    val running by SyncRunner.running.collectAsState()
    var adding by remember { mutableStateOf<SyncStore.Kind?>(null) }
    var notStored by remember { mutableStateOf(false) }
    LaunchedEffect(revision, running) { sources = withContext(Dispatchers.IO) { SyncStore.sources() } }

    fun sync(id: String?) {
        scope.launch(Dispatchers.IO) {
            // A state file that cannot be written (full disk) must not end the app.
            runCatching { SyncRunner.syncAll(id) }.onFailure {
                if (it is CancellationException) throw it
                FileLog.e("ConnectedSources", "Sync failed: $it")
            }
            CoreService.uploadWaiting()
        }
    }

    Text(
        stringResource(if (LocalData.keeps) Res.string.sync_help else Res.string.needs_kept_data),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (pcSettings != null && LocalData.keeps) {
        Text(stringResource(Res.string.sync_pc_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        sources.forEach { s ->
            SourceCard(
                source = s,
                syncing = s.id in running,
                onSync = { sync(s.id) },
                onRemove = {
                    scope.launch {
                        coreOrBusy {
                            // The rebuild first: a busy core leaves the source whole to remove again.
                            ImportDispatch.rebuildWithout(s.files)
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
                    Text(stringResource(Res.string.sync_add_kraken))
                }
            }
            OutlinedButton(onClick = { adding = SyncStore.Kind.BTC }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.sync_add_address))
            }
            if (sources.size > 1) {
                TextButton(onClick = { sync(null) }, enabled = running.isEmpty(), modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.sync_all))
                }
            }
        }
    }

    if (notStored) Text(stringResource(Res.string.sync_not_stored), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

    when (adding) {
        null -> Unit
        SyncStore.Kind.KRAKEN -> KrakenDialog(
            onDismiss = { adding = null },
            onSave = { key, secret ->
                adding = null
                notStored = false
                scope.launch {
                    // A new id each time: a pass of the removed source must not move this one's cursor.
                    val id = "kraken-" + randomId().take(8)
                    val stored = withContext(Dispatchers.IO) {
                        SyncStore.saveKrakenKey(SyncStore.KrakenKey(key.trim(), secret.trim())) &&
                            runCatching { SyncStore.add(SyncStore.Source(id, SyncStore.Kind.KRAKEN, "Kraken")) }.isSuccess
                    }
                    if (!stored) {
                        notStored = true
                        return@launch
                    }
                    revision++
                    sync(id)
                }
            },
        )
        else -> AddressDialog(
            isConnected = { kind, address -> sources.any { it.isSame(kind, address) } },
            onDismiss = { adding = null },
            onSave = { kind, label, address ->
                adding = null
                scope.launch {
                    val id = randomId().take(8)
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
                syncing -> stringResource(Res.string.sync_running)
                source.error != null -> stringResource(Res.string.sync_failed, errorText(source.error))
                source.lastSyncMs > 0 -> pluralStringResource(
                    Res.plurals.sync_status,
                    source.lastAdded,
                    DateFormats.dayTime(Instant.fromEpochMilliseconds(source.lastSyncMs).toLocalDateTime(deviceTimeZone)),
                    source.lastAdded,
                )
                else -> stringResource(Res.string.sync_never)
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
                        when (partial) {
                            ChainSync.PARTIAL_ADDRESSES -> Res.string.sync_partial_addresses
                            ChainSync.PARTIAL_CHANGE -> Res.string.sync_partial_change
                            ChainSync.PARTIAL_UNUSED -> Res.string.sync_partial_unused
                            KrakenSync.PARTIAL_BACKFILL -> Res.string.sync_partial_backfill
                            else -> Res.string.sync_partial_listing
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row {
                TextButton(onClick = onSync, enabled = !syncing, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.sync_now))
                }
                TextButton(onClick = { confirmRemove = true }, enabled = !syncing, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.sync_remove))
                }
            }
        }
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = null,
            text = stringResource(Res.string.sync_remove_question, source.label),
            confirmLabel = stringResource(Res.string.sync_remove),
            onConfirm = onRemove,
            onDismiss = { confirmRemove = false },
        )
    }
}

@Composable
private fun errorText(error: String): String = when (error) {
    "key" -> stringResource(Res.string.sync_error_key)
    "network" -> stringResource(Res.string.sync_error_network)
    "rate" -> stringResource(Res.string.sync_error_rate)
    "reply" -> stringResource(Res.string.sync_error_reply)
    "nonce" -> stringResource(Res.string.sync_error_nonce)
    "no key" -> stringResource(Res.string.sync_error_no_key)
    "key busy" -> stringResource(Res.string.sync_error_key_busy)
    KrakenApi.RATE -> stringResource(Res.string.sync_error_kraken_rate)
    else -> error
}

@Composable
private fun KrakenDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var key by remember { mutableStateOf("") }
    val secretState = remember { TextFieldState() }
    val secret = secretState.text.toString()
    val valid = key.isNotBlank() && secret.isNotBlank() &&
        runCatching { java.util.Base64.getDecoder().decode(secret.trim()) }.isSuccess
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.sync_add_kraken)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.sync_kraken_help), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(value = key, onValueChange = { key = it }, label = { Text(stringResource(Res.string.sync_kraken_key)) }, singleLine = true)
                // The secure field: a keyboard neither suggests nor learns what is typed.
                SecureTextField(state = secretState, label = { Text(stringResource(Res.string.sync_kraken_secret)) })
            }
        },
        confirmButton = { TextButton(onClick = { onSave(key, secret) }, enabled = valid) { Text(stringResource(Res.string.tax_deemed_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun AddressDialog(isConnected: (SyncStore.Kind, String) -> Boolean, onDismiss: () -> Unit, onSave: (SyncStore.Kind, String, String) -> Unit) {
    var kind by remember { mutableStateOf(SyncStore.Kind.BTC) }
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    val known = isValidAddress(kind, address) && isConnected(kind, address)
    val valid = label.isNotBlank() && isValidAddress(kind, address) && !known
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.sync_add_address)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(SyncStore.Kind.BTC to "Bitcoin", SyncStore.Kind.ETH to "Ethereum", SyncStore.Kind.BCH to "Bitcoin Cash")
                        .forEach { (k, name) -> FilterChip(selected = k == kind, onClick = { kind = k }, label = { Text(name) }) }
                }
                Text(
                    stringResource(
                        when (kind) {
                            SyncStore.Kind.ETH -> Res.string.sync_address_help_eth
                            SyncStore.Kind.BCH -> Res.string.sync_address_help_bch
                            else -> Res.string.sync_address_help_btc
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text(stringResource(Res.string.sync_label)) }, singleLine = true)
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(Res.string.sync_address)) },
                    isError = known || (address.isNotBlank() && !isValidAddress(kind, address)),
                    supportingText = if (known) ({ Text(stringResource(Res.string.sync_already_connected)) }) else null,
                    singleLine = true,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(kind, label.trim(), address.trim()) }, enabled = valid) { Text(stringResource(Res.string.tax_deemed_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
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
