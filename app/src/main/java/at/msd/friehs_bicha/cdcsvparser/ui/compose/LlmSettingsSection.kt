package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper

/**
 * The wrap-up summary's model: off, a local OpenAI-compatible server, or
 * Anthropic's API - address, model and key, each saved as it is typed.
 */
@Composable
fun LlmSettingsSection() {
    val context = LocalContext.current.applicationContext
    var provider by remember { mutableStateOf(PreferenceHelper.getLlmProvider(context)) }
    var baseUrl by remember { mutableStateOf(PreferenceHelper.getLlmBaseUrl(context)) }
    var model by remember { mutableStateOf(PreferenceHelper.getLlmModel(context)) }
    var apiKey by remember { mutableStateOf(PreferenceHelper.getLlmApiKey(context)) }

    Column {
        Text(stringResource(R.string.llm_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.llm_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val options = listOf(
            null to R.string.llm_off,
            LlmSummary.Provider.LOCAL to R.string.llm_local,
            LlmSummary.Provider.ANTHROPIC to R.string.llm_anthropic,
        )
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (option, label) ->
                SegmentedButton(
                    selected = provider == option,
                    onClick = {
                        provider = option
                        PreferenceHelper.setLlmProvider(context, option)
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
            onValueChange = { baseUrl = it; PreferenceHelper.setLlmBaseUrl(context, it) },
            label = { Text(stringResource(R.string.llm_endpoint)) },
            placeholder = {
                Text(if (anthropic) LlmSummary.ANTHROPIC_BASE else stringResource(R.string.llm_endpoint_local_hint))
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        TextField(
            value = model,
            onValueChange = { model = it; PreferenceHelper.setLlmModel(context, it) },
            label = { Text(stringResource(R.string.llm_model)) },
            placeholder = {
                Text(if (anthropic) LlmSummary.ANTHROPIC_DEFAULT_MODEL else stringResource(R.string.llm_model_local_hint))
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        ApiKeyField(
            label = stringResource(if (anthropic) R.string.llm_key else R.string.llm_key_optional),
            value = apiKey,
            onValueChange = { apiKey = it; PreferenceHelper.setLlmApiKey(context, it) },
            onClear = { apiKey = ""; PreferenceHelper.setLlmApiKey(context, "") },
        )
    }
}
