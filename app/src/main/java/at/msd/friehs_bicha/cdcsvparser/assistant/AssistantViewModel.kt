package at.msd.friehs_bicha.cdcsvparser.assistant

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The assistant chat of one visit: kept in memory only - closing the screen
 * forgets it (nothing stored, nothing backed up).
 */
class AssistantViewModel : ViewModel() {

    data class Entry(
        val question: String,
        val outcome: AssistantLoop.Outcome? = null,
    ) {
        val pending: Boolean get() = outcome == null
    }

    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set

    val busy: Boolean get() = entries.lastOrNull()?.pending == true

    /** The conversation the model sees: the answered turns only. */
    private var history: List<LlmWire.Message> = emptyList()

    fun ask(endpoint: LlmSummary.Endpoint, question: String, language: String) {
        val q = question.trim()
        if (q.isEmpty() || busy) return
        entries = entries + Entry(q)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val source = CoreToolSource()
                AssistantLoop.ask(
                    question = q,
                    history = history,
                    send = { system, messages, tools, allow -> LlmClient.sendTurn(endpoint, system, messages, tools, allow) },
                    run = { call -> AssistantTools.run(call.name, call.arguments, source) },
                    context = source::context,
                    language = language,
                    today = source.today,
                )
            }
            if (outcome is AssistantLoop.Outcome.Answer) history = outcome.messages
            entries = entries.dropLast(1) + Entry(q, outcome)
        }
    }

    fun clear() {
        if (busy) return
        entries = emptyList()
        history = emptyList()
    }
}
