package at.msd.friehs_bicha.cdcsvparser.assistant

import at.msd.friehs_bicha.cdcsvparser.app.LlmWire
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import kotlinx.datetime.LocalDate

/**
 * One question to the assistant: the model calls tools, the tools answer
 * from the app's figures, until the model writes its answer. Bounded: at
 * most [MAX_ROUNDS] tool rounds, [MAX_CALLS] calls and [MAX_RESULT_TOTAL]
 * characters of results per question - past a limit the model is told so
 * and asked to answer with what it has. A model that cannot call tools gets
 * a fixed summary of the figures instead (the "limited" mode). Pure: the
 * transport and the tools are passed in (JVM-tested with a scripted model).
 */
object AssistantLoop {

    const val MAX_ROUNDS = 8
    const val MAX_CALLS = 20
    const val MAX_RESULT_TOTAL = 24_000

    /** The characters of earlier turns resent with a question; older turns are dropped whole. */
    const val MAX_HISTORY_CHARS = 60_000

    /**
     * The newest whole turns of [messages] (a turn starts at a user message)
     * that fit [budget] characters; the newest turn is always kept.
     */
    fun trimHistory(messages: List<Message>, budget: Int = MAX_HISTORY_CHARS): List<Message> {
        var size = 0
        var start = messages.size
        for (i in messages.indices.reversed()) {
            size += sizeOf(messages[i])
            if (messages[i] is Message.User) {
                if (size > budget && start < messages.size) break
                start = i
            }
        }
        return messages.subList(start, messages.size).toList()
    }

    private fun sizeOf(m: Message): Int = when (m) {
        is Message.User -> m.text.length
        is Message.Assistant -> m.text.length + m.calls.sumOf { it.name.length + it.arguments.length }
        is Message.Results -> m.results.sumOf { it.content.length }
    }

    enum class Limit { ROUNDS, CALLS, RESULTS }

    /** A tool the model used for this answer: shown as a chip, tap = [content]. */
    data class Used(val label: String, val content: String, val isError: Boolean)

    sealed interface Outcome {
        val messages: List<Message>
        val used: List<Used>

        data class Answer(
            val text: String,
            override val messages: List<Message>,
            override val used: List<Used>,
            val limit: Limit? = null,
            /** The model could not call tools: answered from the fixed summary. */
            val limited: Boolean = false,
        ) : Outcome

        data class Failed(
            val reason: String,
            val refused: Boolean,
            override val messages: List<Message>,
            override val used: List<Used>,
        ) : Outcome
    }

    fun systemPrompt(language: String, today: LocalDate, limited: Boolean): String = buildString {
        append("You answer questions about the user's own finances, tracked in a personal finance app. ")
        append("Today is $today. Amounts are in EUR. ")
        // A model echoed "134.326" (EUR) into German, where it reads as thousands.
        append("Tool figures use '.' as the decimal point and no thousands separator; ")
        append("write amounts in the answer language's usual number format. ")
        if (limited) {
            append("Use only the figures given in the user's message. ")
        } else {
            append("Look every figure up with the tools; call several tools when needed. ")
        }
        append("Every number in your answer must come from those figures - never estimate or invent one. ")
        append("If the data does not cover the question, say so. ")
        append("Informational only: no investment or tax advice. Answer briefly, plain text, short lists are fine. ")
        append("Write in $language.")
    }

    /**
     * Answers [question] after [history] (earlier turns of this chat).
     * [send] makes one model round; [run] runs one tool call; [context]
     * builds the fixed summary for a model without tool calling; [onUsed]
     * hears of every lookup as it is made (the running answer's chips).
     */
    fun ask(
        question: String,
        history: List<Message>,
        send: (system: String, messages: List<Message>, tools: List<LlmWire.Tool>, allowTools: Boolean) -> Turn,
        run: (LlmWire.ToolCall) -> AssistantTools.Output,
        context: () -> String,
        language: String,
        today: LocalDate,
        onUsed: (Used) -> Unit = {},
    ): Outcome {
        val messages = history.toMutableList()
        messages += Message.User(question)
        val used = mutableListOf<Used>()
        var calls = 0
        var resultChars = 0
        var limit: Limit? = null
        val system = systemPrompt(language, today, limited = false)
        var round = 0
        while (true) {
            // Past a limit: the tools stay defined (the history names them) but may not be called.
            when (val turn = send(system, messages, AssistantTools.catalogue, limit == null)) {
                is Turn.Answer -> {
                    messages += Message.Assistant(turn.text)
                    return Outcome.Answer(turn.text, messages, used, limit)
                }
                is Turn.Refused -> return Outcome.Failed("refused", true, messages, used)
                is Turn.Failed -> {
                    // A server without tool support says so on the first round.
                    if (round == 0 && mentionsTools(turn.message)) {
                        return limitedAnswer(question, history, send, context, language, today, onUsed)
                    }
                    return Outcome.Failed(turn.message, false, messages, used)
                }
                is Turn.Calls -> {
                    if (limit != null) {
                        // The model keeps calling after being told to stop.
                        return Outcome.Failed("the model did not stop looking things up", false, messages, used)
                    }
                    round++
                    messages += Message.Assistant(turn.text, turn.calls)
                    val results = turn.calls.map { call ->
                        calls++
                        when {
                            calls > MAX_CALLS -> {
                                limit = Limit.CALLS
                                LlmWire.ToolResult(call.id, call.name, "limit reached: answer with what you have", isError = true)
                            }
                            resultChars >= MAX_RESULT_TOTAL -> {
                                limit = Limit.RESULTS
                                LlmWire.ToolResult(call.id, call.name, "result budget used up: answer with what you have", isError = true)
                            }
                            else -> {
                                val out = run(call)
                                val room = MAX_RESULT_TOTAL - resultChars
                                val content = if (out.content.length > room) out.content.take(room) + "\n(truncated)" else out.content
                                resultChars += content.length
                                used += Used(out.label, content, out.isError).also(onUsed)
                                LlmWire.ToolResult(call.id, call.name, content, out.isError)
                            }
                        }
                    }
                    messages += Message.Results(results)
                    if (limit == null && round >= MAX_ROUNDS) limit = Limit.ROUNDS
                }
            }
        }
    }

    private fun limitedAnswer(
        question: String,
        history: List<Message>,
        send: (String, List<Message>, List<LlmWire.Tool>, Boolean) -> Turn,
        context: () -> String,
        language: String,
        today: LocalDate,
        onUsed: (Used) -> Unit,
    ): Outcome {
        val facts = context()
        // Earlier tool rounds mean nothing to a model without tools: only the text turns go along.
        val plain = history.filter { it is Message.User || (it is Message.Assistant && it.calls.isEmpty()) }
        val messages = plain + Message.User("$question\n\nThe figures:\n$facts")
        val used = listOf(Used("summary", facts, false).also(onUsed))
        return when (val turn = send(systemPrompt(language, today, limited = true), messages, emptyList(), false)) {
            is Turn.Answer -> Outcome.Answer(turn.text, messages + Message.Assistant(turn.text), used, limited = true)
            is Turn.Refused -> Outcome.Failed("refused", true, messages, used)
            is Turn.Failed -> Outcome.Failed(turn.message, false, messages, used)
            is Turn.Calls -> Outcome.Failed("the model asked for tools it was not given", false, messages, used)
        }
    }

    private fun mentionsTools(message: String): Boolean =
        message.contains("tool", ignoreCase = true) || message.contains("function", ignoreCase = true)
}
