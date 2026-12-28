package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_no_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/**
 * The display currency setting: EUR / USD / CHF / GBP chips and the rate in
 * use. Every stored figure stays EUR; only what is shown converts.
 */
@Composable
fun DisplayCurrencySection() {
    val scope = rememberCoroutineScope()
    val state by DisplayCurrency.state.collectAsState()
    var selected by remember { mutableStateOf(UiPrefs.displayCurrency) }
    var loading by remember { mutableStateOf(false) }

    Column {
        Text(stringResource(Res.string.display_currency_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(Res.string.display_currency_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            DisplayCurrency.CODES.forEachIndexed { index, code ->
                SegmentedButton(
                    selected = code == selected,
                    onClick = {
                        selected = code
                        loading = true
                        scope.launch {
                            withContext(Dispatchers.IO) { DisplayRates.select(code) }
                            loading = false
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, DisplayCurrency.CODES.size),
                    modifier = Modifier.a11yTarget(),
                ) { Text(code) }
            }
        }
        val caption = when {
            selected == "EUR" -> null
            state.code == selected ->
                stringResource(Res.string.display_currency_rate, Fmt.fixed(state.perEur, 4, LocalLocale.current.toLanguageTag()), DisplayCurrency.symbolOf(selected))
            loading -> stringResource(Res.string.display_currency_loading, selected)
            else -> stringResource(Res.string.display_currency_no_rate, selected)
        }
        caption?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
