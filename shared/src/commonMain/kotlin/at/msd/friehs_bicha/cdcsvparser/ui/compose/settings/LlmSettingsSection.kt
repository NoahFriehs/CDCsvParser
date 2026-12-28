package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmProbe
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_anthropic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_endpoint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_endpoint_local_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_key_optional
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_model
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_model_local_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_test
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_test_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_test_ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_test_running
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The wrap-up summary's model: off, a local OpenAI-compatible server, or
 * Anthropic's API - address, model and key, each saved as it is typed. The
 * connection test lists the server's models; a local server's list feeds
 * the model field's menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmSettingsSection() {
    var provider by remember { mutableStateOf(ServicePrefs.llmProvider) }
    var baseUrl by remember { mutableStateOf(ServicePrefs.llmBaseUrl) }
    var model by remember { mutableStateOf(ServicePrefs.llmModel) }
    var apiKey by remember { mutableStateOf(ServicePrefs.llmApiKey) }
    var keyStored by remember { mutableStateOf(true) }
    // null = not tested since the last change of provider, address or key.
    var probe by remember { mutableStateOf<LlmProbe.Result?>(null) }
    var probing by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The page's app bar already says "AI": no section title of its own.
    Column {
        Text(
            stringResource(Res.string.llm_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val options = listOf(
            null to Res.string.llm_off,
            LlmSummary.Provider.LOCAL to Res.string.llm_local,
            LlmSummary.Provider.ANTHROPIC to Res.string.llm_anthropic,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (option, label) ->
                SegmentedButton(
                    selected = provider == option,
                    onClick = {
                        probe = null
                        // The typed key belongs to the provider before.
                        ServicePrefs.llmKeyTyping.flush()
                        ServicePrefs.llmProvider = option
                        provider = ServicePrefs.llmProvider
                        baseUrl = ServicePrefs.llmBaseUrl
                        model = ServicePrefs.llmModel
                        apiKey = ServicePrefs.llmApiKey
                        // Refused: the key of the provider before could not be moved.
                        keyStored = provider == option
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(label)) }
            }
        }
        val current = provider ?: return@Column
        val anthropic = current == LlmSummary.Provider.ANTHROPIC
        Spacer(Modifier.height(8.dp))
        TextField(
            value = baseUrl,
            onValueChange = { baseUrl = it; probe = null; ServicePrefs.llmBaseUrl = it },
            label = { Text(stringResource(Res.string.llm_endpoint)) },
            placeholder = {
                Text(if (anthropic) LlmSummary.ANTHROPIC_BASE else stringResource(Res.string.llm_endpoint_local_hint))
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        val listed = (probe as? LlmProbe.Result.Ok)?.models.orEmpty().takeIf { !anthropic }.orEmpty()
        ExposedDropdownMenuBox(
            expanded = modelMenu && listed.isNotEmpty(),
            onExpandedChange = { modelMenu = it },
        ) {
            TextField(
                value = model,
                onValueChange = { model = it; ServicePrefs.llmModel = it },
                label = { Text(stringResource(Res.string.llm_model)) },
                placeholder = {
                    Text(if (anthropic) LlmSummary.ANTHROPIC_DEFAULT_MODEL else stringResource(Res.string.llm_model_local_hint))
                },
                trailingIcon = if (listed.isEmpty()) null else {
                    { ExposedDropdownMenuDefaults.TrailingIcon(modelMenu) }
                },
                singleLine = true,
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = listed.isNotEmpty())
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(
                expanded = modelMenu && listed.isNotEmpty(),
                onDismissRequest = { modelMenu = false },
            ) {
                listed.forEach { id ->
                    DropdownMenuItem(
                        text = { Text(id) },
                        onClick = {
                            model = id
                            modelMenu = false
                            ServicePrefs.llmModel = id
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        ApiKeyField(
            label = stringResource(if (anthropic) Res.string.llm_key else Res.string.llm_key_optional),
            value = apiKey,
            onValueChange = { typed ->
                apiKey = typed
                probe = null
                ServicePrefs.llmKeyTyping.later { keyStored = ServicePrefs.storeLlmApiKey(typed) }
            },
            onClear = {
                apiKey = ""
                probe = null
                ServicePrefs.llmKeyTyping.later { keyStored = ServicePrefs.storeLlmApiKey("") }
            },
            stored = keyStored,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                val endpoint = LlmSummary.Endpoint(current, baseUrl, model, apiKey)
                probing = true
                scope.launch {
                    val answer = withContext(Dispatchers.IO) { LlmClient.probe(endpoint) }
                    // Changed meanwhile: it says nothing about the present settings.
                    if (endpoint.provider == provider && endpoint.baseUrl == baseUrl && endpoint.apiKey == apiKey) probe = answer
                    probing = false
                }
            },
            enabled = !probing,
            modifier = Modifier.a11yTarget(),
        ) { Text(stringResource(if (probing) Res.string.llm_test_running else Res.string.llm_test)) }
        val status = when (val p = probe) {
            null -> null
            is LlmProbe.Result.Ok -> pluralStringResource(Res.plurals.llm_test_ok, p.models.size, p.latencyMs, p.models.size)
            is LlmProbe.Result.Failed -> stringResource(Res.string.llm_test_failed, p.message)
        }
        if (status != null && !probing) {
            Text(
                status,
                style = MaterialTheme.typography.bodySmall,
                color = if (probe is LlmProbe.Result.Ok) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
    }
}
