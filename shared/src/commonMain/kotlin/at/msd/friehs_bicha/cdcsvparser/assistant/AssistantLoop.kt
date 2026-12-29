package at.msd.friehs_bicha.cdcsvparser.assistant

import at.msd.friehs_bicha.cdcsvparser.app.LlmContext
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

    /** A result shorter than that answers nothing. */
    private const val MIN_RESULT_TOKENS = 150

    /** What a result adds around its text, or takes when it only says that there is no room. */
    private const val NOTICE_TOKENS = 40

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

    /** The newest whole turns of [messages] that take at most [tokens]; none if not even the last one does. */
    private fun newestTurns(messages: List<Message>, tokens: Int): List<Message> {
        var size = 0
        var start = messages.size
        for (i in messages.indices.reversed()) {
            size += LlmContext.tokens(messages[i])
            if (size > tokens) break
            if (messages[i] is Message.User) start = i
        }
        return messages.drop(start)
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
            /** Earlier turns were left out: the model could not have read them all. */
            val forgotEarlier: Boolean = false,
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
     * [contextTokens] is what the model can read: the chat so far and the
     * results are cut to it. null = not known, only the fixed limits hold.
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
        contextTokens: Int? = null,
    ): Outcome {
        val system = systemPrompt(language, today, limited = false)
        val room = contextTokens?.let { LlmContext.room(it, system, AssistantTools.catalogue) }
        // At most half of it for the chat so far: the lookups need the rest.
        val kept = room?.let { newestTurns(history, it / 2 - LlmContext.tokens(Message.User(question))) } ?: history
        val forgot = kept.size < history.size
        val messages = kept.toMutableList()
        messages += Message.User(question)
        val used = mutableListOf<Used>()
        var calls = 0
        var resultChars = 0
        var limit: Limit? = null
        var round = 0
        while (true) {
            // Past a limit the model may not call them any more ([LlmWire] knows how to say it to each kind of server).
            when (val turn = send(system, messages, AssistantTools.catalogue, limit == null)) {
                is Turn.Answer -> {
                    messages += Message.Assistant(turn.text)
                    return Outcome.Answer(turn.text, messages, used, limit, forgotEarlier = forgot)
                }
                is Turn.Refused -> return Outcome.Failed("refused", true, messages, used)
                is Turn.Failed -> {
                    // A server without tool support says so on the first round.
                    if (round == 0 && mentionsTools(turn.message)) {
                        return limitedAnswer(question, history, send, context, language, today, onUsed, contextTokens)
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
                    // What this round's results can take of the model's room, without the framing of each.
                    var left = room?.let { it - LlmContext.tokens(messages) - turn.calls.size * NOTICE_TOKENS }
                    val results = turn.calls.mapIndexed { index, call ->
                        calls++
                        // Several calls share it: the first one must not take it all. Too little for each: the first ones get enough.
                        val share = left?.let { maxOf(it / (turn.calls.size - index), minOf(it, MIN_RESULT_TOKENS)) } ?: Int.MAX_VALUE
                        when {
                            calls > MAX_CALLS -> {
                                limit = Limit.CALLS
                                LlmWire.ToolResult(call.id, call.name, "limit reached: answer with what you have", isError = true)
                            }
                            resultChars >= MAX_RESULT_TOTAL || share < MIN_RESULT_TOKENS -> {
                                limit = Limit.RESULTS
                                LlmWire.ToolResult(call.id, call.name, "result budget used up: answer with what you have", isError = true)
                            }
                            else -> {
                                val out = run(call)
                                val content = AssistantTools.cutAtLine(out.content, minOf(MAX_RESULT_TOTAL - resultChars, share))
                                resultChars += content.length
                                left = left?.minus(LlmContext.figures(content))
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
        contextTokens: Int?,
    ): Outcome {
        val facts = context()
        val system = systemPrompt(language, today, limited = true)
        // Earlier tool rounds mean nothing to a model without tools: only the text turns go along.
        val texts = history.filter { it is Message.User || (it is Message.Assistant && it.calls.isEmpty()) }
        val plain = contextTokens?.let {
            newestTurns(texts, LlmContext.room(it, system, emptyList()) - LlmContext.tokens(Message.User(question)) - LlmContext.figures(facts))
        } ?: texts
        val messages = plain + Message.User("$question\n\nThe figures:\n$facts")
        val used = listOf(Used("summary", facts, false).also(onUsed))
        return when (val turn = send(system, messages, emptyList(), false)) {
            is Turn.Answer -> Outcome.Answer(turn.text, messages + Message.Assistant(turn.text), used, limited = true, forgotEarlier = plain.size < texts.size)
            is Turn.Refused -> Outcome.Failed("refused", true, messages, used)
            is Turn.Failed -> Outcome.Failed(turn.message, false, messages, used)
            is Turn.Calls -> Outcome.Failed("the model asked for tools it was not given", false, messages, used)
        }
    }

    private fun mentionsTools(message: String): Boolean =
        message.contains("tool", ignoreCase = true) || message.contains("function", ignoreCase = true)
}
