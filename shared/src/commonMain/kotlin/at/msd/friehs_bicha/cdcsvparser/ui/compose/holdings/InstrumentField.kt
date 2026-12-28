package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
import at.msd.friehs_bicha.cdcsvparser.price.InstrumentSearch
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.instrument_ambiguous
import at.msd.friehs_bicha.cdcsvparser.shared.resources.instrument_coin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.instrument_security
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartBenchmark
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.typedInstrument
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** What the user typed into an [InstrumentField], and what they picked from its hits. */
@Stable
internal class InstrumentInput(
    initial: Instrument?,
    private val typed: (String, List<Instrument>) -> Instrument? = { symbol, hits -> typedInstrument(symbol, hits) },
) {
    enum class Problem { INVALID, AMBIGUOUS }

    var text by mutableStateOf(initial?.symbol.orEmpty())
        private set
    var picked by mutableStateOf(initial)
        private set
    var hits by mutableStateOf<List<Instrument>>(emptyList())
    var problem by mutableStateOf<Problem?>(null)
        private set

    fun type(value: String) {
        text = value
        picked = null
        problem = null
    }

    fun pick(hit: Instrument) {
        text = hit.symbol
        picked = hit
        hits = emptyList()
        problem = null
    }

    /** The core refused the entry. */
    fun refuse() {
        problem = Problem.INVALID
    }

    /** The choice as it stands while the user types; null = none yet. */
    fun current(): Instrument? = picked ?: ChartBenchmark.normalize(text)?.let { typed(it, hits) }

    /** The choice on Save; null = [problem] says why there is none. */
    fun take(): Instrument? {
        picked?.let { return it }
        val symbol = ChartBenchmark.normalize(text)
        val choice = symbol?.let { typed(it, hits) }
        problem = if (choice != null) null else if (symbol == null) Problem.INVALID else Problem.AMBIGUOUS
        return choice
    }
}

/** A coin or a security by name or ticker: what matches is listed below the field, a tap picks it. */
@Composable
internal fun InstrumentField(input: InstrumentInput, label: String, invalidText: String) {
    LaunchedEffect(input.text, input.picked) {
        input.hits = emptyList()
        val query = input.text.trim()
        if (query.length < 2 || input.picked != null) return@LaunchedEffect
        // Every letter is a query of its own: only the one the typing stops at is asked.
        delay(600)
        input.hits = withContext(Dispatchers.IO) { InstrumentSearch.find(query) }
    }
    Column {
        TextField(
            value = input.text,
            onValueChange = input::type,
            label = { Text(label) },
            singleLine = true,
            isError = input.problem != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth(),
        )
        input.problem?.let {
            Text(
                if (it == InstrumentInput.Problem.INVALID) invalidText else stringResource(Res.string.instrument_ambiguous),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        input.picked?.name?.ifEmpty { null }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        Column(modifier = Modifier.heightIn(max = 280.dp).pcVerticalScroll(rememberScrollState())) {
            input.hits.forEach { hit ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .a11yTarget()
                        .clickable(role = Role.Button) { input.pick(hit) }
                        .padding(vertical = 8.dp),
                ) {
                    Text(hit.name.ifEmpty { hit.symbol }, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        listOf(hit.symbol, kindLabel(hit.kind), hit.venue).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun kindLabel(kind: InstrumentKind?): String = when (kind) {
    InstrumentKind.COIN -> stringResource(Res.string.instrument_coin)
    InstrumentKind.STOCK -> stringResource(Res.string.instrument_security)
    null -> ""
}
