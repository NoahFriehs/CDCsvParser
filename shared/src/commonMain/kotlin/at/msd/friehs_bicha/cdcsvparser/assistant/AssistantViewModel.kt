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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlinx.coroutines.IO
import kotlin.time.TimeSource

/**
 * The assistant chat of one visit: kept in memory only - closing the screen
 * forgets it (nothing stored, nothing backed up).
 */
class AssistantViewModel : ViewModel() {

    data class Entry(
        val question: String,
        val outcome: AssistantLoop.Outcome? = null,
        /** Earlier turns were dropped from what the model sees next (the length cap). */
        val forgotEarlier: Boolean = false,
    ) {
        val pending: Boolean get() = outcome == null
    }

    /** The running answer: the current round's thinking and text, the lookups so far. */
    data class Live(
        val reasoning: String = "",
        val answer: String = "",
        val used: List<AssistantLoop.Used> = emptyList(),
        /** Stop was pressed; the round is being cut off. */
        val stopping: Boolean = false,
    )

    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set

    private val _live = MutableStateFlow<Live?>(null)

    /** Null when no answer runs. Published at most every [PUBLISH_MS], not per token. */
    val live: StateFlow<Live?> = _live

    val busy: Boolean get() = entries.lastOrNull()?.pending == true

    /** The conversation the model sees: the answered turns only. */
    private var history: List<LlmWire.Message> = emptyList()

    @Volatile private var handle: LlmClient.Handle? = null

    fun ask(endpoint: LlmSummary.Endpoint, question: String, language: String) {
        val q = question.trim()
        if (q.isEmpty() || busy) return
        entries = entries + Entry(q)
        val h = LlmClient.Handle().also { handle = it }
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                // Everything below runs on this one IO thread, in order.
                var current = Live()
                val clock = TimeSource.Monotonic.markNow()
                var lastPublish = 0L
                fun publish(next: Live, force: Boolean) {
                    current = next.copy(stopping = h.cancelled)
                    val now = clock.elapsedNow().inWholeNanoseconds
                    if (force || now - lastPublish >= PUBLISH_MS * 1_000_000) {
                        _live.value = current
                        lastPublish = now
                    }
                }
                publish(current, force = true)
                val streams = endpoint.provider == LlmSummary.Provider.LOCAL
                val source = CoreToolSource()
                AssistantLoop.ask(
                    question = q,
                    history = history,
                    send = { system, messages, tools, allow ->
                        if (streams) {
                            // Each round shows only its own text: a round that ends in lookups was a preamble.
                            publish(current.copy(reasoning = "", answer = ""), force = true)
                            LlmClient.streamTurn(endpoint, system, messages, tools, allow, h) { shown ->
                                publish(current.copy(reasoning = shown.reasoning, answer = shown.answer), force = false)
                            }
                        } else {
                            LlmClient.sendTurn(endpoint, system, messages, tools, allow, h)
                        }
                    },
                    run = { call -> AssistantTools.run(call.name, call.arguments, source) },
                    context = source::context,
                    language = language,
                    today = source.today,
                    onUsed = { used -> publish(current.copy(used = current.used + used), force = true) },
                    contextTokens = LlmClient.contextWindow(endpoint, h),
                )
            }
            handle = null
            _live.value = null
            var forgot = false
            if (outcome is AssistantLoop.Outcome.Answer) {
                history = AssistantLoop.trimHistory(outcome.messages)
                forgot = outcome.forgotEarlier || history.size < outcome.messages.size
            }
            entries = entries.dropLast(1) + Entry(q, outcome, forgot)
        }
    }

    /** Stops the running answer; it ends as "stopped" and the chat history stays as it was. */
    fun stop() {
        val h = handle ?: return
        h.cancel()
        _live.value = _live.value?.copy(stopping = true)
    }

    fun clear() {
        if (busy) return
        entries = emptyList()
        history = emptyList()
    }

    override fun onCleared() {
        handle?.cancel()
    }

    private companion object {
        const val PUBLISH_MS = 100L
    }
}
