package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.assistant.AssistantLoop
import at.msd.friehs_bicha.cdcsvparser.assistant.AssistantViewModel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_again
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_close
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_consent
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_consent_agree
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_forgot_earlier
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_hidden
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_hidden_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_intro
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_limit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_limited
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_no_endpoint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_open_ai_settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_q_dividends
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_q_net_worth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_q_spending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_q_tax
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_refused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_send
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_sent_to
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_stop
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_stopped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_stopping
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_thinking
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_used
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_auto_awesome_24
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EmptyState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.markedText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import org.jetbrains.compose.resources.stringResource

/** Goes up with every kind of figure the consent text gains (2 = cash flows, returns, goals, FIRE). */
private const val CONSENT_SCOPE = "v2"

/** What is stored once the user agreed to send the figures to [host]. */
fun assistantAgreement(host: String): String = "$host $CONSENT_SCOPE"

/**
 * More → Assistant: questions about the user's own money, answered by the
 * configured model from the app's figures (it looks them up with read-only
 * tools). The chat lives as long as the screen.
 */
@Composable
fun AssistantScreen(vm: AssistantViewModel = viewModel { AssistantViewModel() }, onOpenAiSettings: () -> Unit = {}) {
    var endpoint by remember { mutableStateOf<LlmSummary.Endpoint?>(null) }
    // The host consented to; "" = never (loaded), null = still loading.
    var consentHost by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val (ep, agreed) = withContext(Dispatchers.IO) {
            LlmClient.configured() to UiPrefs.assistantConsentHost.orEmpty()
        }
        endpoint = ep
        consentHost = agreed
    }
    val language = remember { Fmt.displayLanguageEnglish() }
    val e = endpoint
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (consentHost == null) return@Column
        // Without a usable address (no server, no key, no model) there is nobody to ask, nor to agree to.
        val host = remember(e) { e?.let { LlmSummary.request(it, "", "").getOrNull() }?.let { LlmSummary.hostOf(it.url) } }
        if (e == null || host == null) {
            EmptyState(
                modifier = Modifier.pcVerticalScroll(rememberScrollState()),
                icon = Res.drawable.ic_auto_awesome_24,
                title = stringResource(Res.string.assistant_empty_title),
                text = stringResource(Res.string.assistant_no_endpoint),
                action = stringResource(Res.string.assistant_open_ai_settings),
                onAction = onOpenAiSettings,
            )
            return@Column
        }
        // Agreed once per endpoint: another host gets the figures only after its own consent.
        // Agreed to the list of figures shown then: a longer list is a new question.
        val agreement = assistantAgreement(host)
        if (consentHost != agreement) {
            ConsentCard(host) {
                consentHost = agreement
                PreferenceStore.saveInBackground { UiPrefs.setAssistantConsentHost(agreement) }
            }
            return@Column
        }
        val live by vm.live.collectAsState()
        BoxWithConstraints {
            AssistantContent(
                entries = vm.entries,
                busy = vm.busy,
                host = host,
                onAsk = { q -> vm.ask(e, q, language) },
                onClear = vm::clear,
                live = live,
                onStop = vm::stop,
                showCaption = maxHeight >= CAPTION_MIN_HEIGHT,
            )
        }
    }
}

/** Within this of the end the list follows a growing answer. */
private const val FOLLOW_SLACK_PX = 48

/** Below this height (landscape with the keyboard open) the caption row makes room for the field. */
private val CAPTION_MIN_HEIGHT = 200.dp

/** The chat (stateless: the screenshot test renders it). */
@Composable
fun AssistantContent(
    entries: List<AssistantViewModel.Entry>,
    busy: Boolean,
    host: String,
    onAsk: (String) -> Unit,
    onClear: () -> Unit,
    /** The running answer (null = none runs). */
    live: AssistantViewModel.Live? = null,
    onStop: () -> Unit = {},
    /** The row naming the answering host, with "Clear chat". */
    showCaption: Boolean = true,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var shown by remember { mutableStateOf<AssistantLoop.Used?>(null) }
    val scroll = rememberScrollState()
    LaunchedEffect(entries.size, entries.lastOrNull()?.pending) { scroll.animateScrollTo(scroll.maxValue) }
    // The running answer grows at the bottom: keep it in view.
    // ... unless the user scrolled up to read.
    var follows by remember { mutableStateOf(true) }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress }.collect { if (!it) follows = scroll.value >= scroll.maxValue - FOLLOW_SLACK_PX }
    }
    LaunchedEffect(live) { if (live != null && follows) scroll.scrollTo(scroll.maxValue) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showCaption) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.assistant_sent_to, host),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear, enabled = !busy, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.assistant_clear))
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .pcVerticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (entries.isEmpty()) {
                Text(stringResource(Res.string.assistant_intro), style = MaterialTheme.typography.bodyMedium)
                StarterQuestions(enabled = !busy, onAsk = onAsk)
            }
            entries.forEach { entry -> EntryView(entry, if (entry.pending) live else null, onAgain = { onAsk(entry.question) }.takeIf { !busy }) { shown = it } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(stringResource(Res.string.assistant_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (!busy && input.isNotBlank()) {
                        onAsk(input)
                        input = ""
                    }
                }),
                modifier = Modifier.weight(1f),
            )
            if (busy) {
                val stopping = live?.stopping == true
                OutlinedButton(onClick = onStop, enabled = !stopping, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(if (stopping) Res.string.assistant_stopping else Res.string.assistant_stop))
                }
            } else {
                Button(
                    onClick = {
                        onAsk(input)
                        input = ""
                    },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(Res.string.assistant_send)) }
            }
        }
    }
    shown?.let { used ->
        AlertDialog(
            onDismissRequest = { shown = null },
            title = { Text(used.label) },
            text = {
                // Opened only from an answer the user revealed (or with privacy off).
                Text(
                    used.content,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.pcVerticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { shown = null }) { Text(stringResource(Res.string.assistant_close)) } },
        )
    }
}

@Composable
private fun StarterQuestions(enabled: Boolean, onAsk: (String) -> Unit) {
    val (lastMonth, lastYear) = remember {
        Fmt.monthName(YearMonth.now().minusMonths(1).month.number) to
            LocalDate.now().year - 1
    }
    val questions = listOf(
        stringResource(Res.string.assistant_q_net_worth),
        stringResource(Res.string.assistant_q_spending, lastMonth),
        stringResource(Res.string.assistant_q_dividends),
        stringResource(Res.string.assistant_q_tax, lastYear),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        questions.forEach { q ->
            SuggestionChip(onClick = { onAsk(q) }, enabled = enabled, label = { Text(q) })
        }
    }
}

@Composable
private fun EntryView(
    entry: AssistantViewModel.Entry,
    live: AssistantViewModel.Live?,
    /** Asks a failed question again; null while another one runs. */
    onAgain: (() -> Unit)?,
    onShowUsed: (AssistantLoop.Used) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.align(Alignment.End).widthIn(max = 320.dp),
        ) {
            Text(entry.question, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(10.dp))
        }
        // In privacy mode an answer stays hidden until tapped.
        // Follows the privacy switch: turning it on hides revealed answers again.
        var revealed by remember(entry, Privacy.hidden) { mutableStateOf(!Privacy.hidden) }
        Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (val o = entry.outcome) {
                    null -> RunningAnswer(live, hidden = !revealed)
                    is AssistantLoop.Outcome.Answer -> {
                        if (o.limited) Note(stringResource(Res.string.assistant_limited))
                        if (revealed) {
                            SelectionContainer { Text(remember(o.text) { markedText(o.text) }, style = MaterialTheme.typography.bodyMedium) }
                        } else {
                            Text(
                                stringResource(tapText(Res.string.assistant_hidden, Res.string.assistant_hidden_pc)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { revealed = true }.a11yTarget(),
                            )
                        }
                        o.limit?.let { Note(stringResource(Res.string.assistant_limit)) }
                        if (entry.forgotEarlier) Note(stringResource(Res.string.assistant_forgot_earlier))
                    }
                    is AssistantLoop.Outcome.Failed -> if (o.reason == LlmClient.STOPPED) {
                        Note(stringResource(Res.string.assistant_stopped))
                    } else {
                        Text(
                            if (o.refused) stringResource(Res.string.assistant_refused) else stringResource(Res.string.assistant_failed, o.reason),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (onAgain != null) {
                            TextButton(onClick = onAgain, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.assistant_again)) }
                        }
                    }
                }
                val used = entry.outcome?.used ?: live?.used.orEmpty()
                if (used.isNotEmpty()) {
                    Text(stringResource(Res.string.assistant_used), style = MaterialTheme.typography.labelSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        used.forEach { u ->
                            AssistChip(
                                onClick = { if (revealed) onShowUsed(u) else revealed = true },
                                label = { Text(u.label) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The answer while it runs: the model's thinking greyed, the text so far.
 * In privacy mode only "Thinking…" - the answer is revealed when it is done.
 */
@Composable
private fun RunningAnswer(live: AssistantViewModel.Live?, hidden: Boolean) {
    val answer = live?.answer.orEmpty().takeUnless { hidden }.orEmpty()
    val reasoning = live?.reasoning.orEmpty().takeUnless { hidden }.orEmpty()
    if (answer.isEmpty()) Text(stringResource(Res.string.assistant_thinking), style = MaterialTheme.typography.bodyMedium)
    if (reasoning.isNotEmpty() && answer.isEmpty()) {
        // The tail only: a reasoning model thinks for pages.
        Note(if (reasoning.length > REASONING_TAIL) "…" + reasoning.takeLast(REASONING_TAIL) else reasoning)
    }
    if (answer.isNotEmpty()) Text(remember(answer) { markedText(answer) }, style = MaterialTheme.typography.bodyMedium)
}

private const val REASONING_TAIL = 600

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ConsentCard(host: String, onAgree: () -> Unit) {
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth().pcVerticalScroll(rememberScrollState())) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.assistant_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.assistant_consent, host), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAgree, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.assistant_consent_agree)) }
        }
    }
}
