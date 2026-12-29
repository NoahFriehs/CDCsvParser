package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.ToolCall
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.ToolResult
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import at.msd.friehs_bicha.cdcsvparser.assistant.AssistantLoop
import at.msd.friehs_bicha.cdcsvparser.assistant.AssistantTools
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import at.msd.friehs_bicha.cdcsvparser.assistant.txRowOf
import at.msd.friehs_bicha.cdcsvparser.assistant.walletRowsOf
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionType
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The assistant's tools over a fake source, and its loop against a scripted model. */
class AssistantTest {

    /** The price sources answer 0 for a coin none of them knows: no value, and never "worth 0". */
    @Test
    fun aCoinWithoutAPriceIsNotWorthZero() {
        val wallets = listOf(Wallet(1, "BTC", 2.0), Wallet(2, "JUNK", 5.0), Wallet(3, "NEVERASKED", 7.0), Wallet(4, "EUR", 12.5))
        val rows = walletRowsOf(wallets, mapOf("BTC" to 100.0, "JUNK" to 0.0), emptyMap())
        assertEquals(listOf(200.0, null, null, 12.5), rows.map { it.valueEur })
    }

    private class FakeSource : AssistantTools.ToolSource {
        val queries = mutableListOf<String>()
        var merchants = (1..15).map { "MER;Shop $it;GROCERIES;10;1;0" }
        var description: String? = null
        override val today: LocalDate = LocalDate(2026, 6, 10)
        override fun query(q: String): List<String> {
            queries += q
            return when {
                q == "SPEND;2026-05" -> listOf("CAT;GROCERIES;212.40;14", "CAT;DINING;80;3")
                q == "MERCHANTS;2026-05" -> merchants
                q.startsWith("TAX;") -> listOf(
                    "TY;2025;100;0;0;100;27.5;1;0",
                    "TY;2024;5;0;0;5;1.38;1;0",
                    "TS;2025;10;0;4;2;16;4.4;0;OWED;1;0",
                    "TD;2025-03-01;BTC;0.1;500;400;100;NEU",
                    "TW;NOPRICE;ETH;2025-02-01",
                    "TW;NOPRICE;SOL;2024-05-01",
                    "TW;DEEMED;2024;0",
                    "TW;INCOMPLETE;2023;2",
                    "TW;UNCOVERED;ADA;3",
                    "TC;2025;110;2;30.75;0",
                    "TDC;2025;IE00B4L5Y983;12",
                    "TOI;2022;300",
                )
                q == "FLOWS" -> listOf(
                    "FM;2024-12;1000;400;1;0;100;0;499;1", "FM;2025-01;2000;900;2;50;500;0;548;1", "FM;2025-02;2000;800;0;0;700;0;500;1",
                    "FM;2025-03;0;120;0;0;0;0;0;0", "FD;INVEST;tr;1300;3;2024-12-02;2025-02-02",
                    "FD;INCOME;Employer;24000;12;2024-03-01;2025-02-28", "FD;INCOME;Erika Muster;40;2;2025-01-02;2025-02-02", "FP;k;Employer;12;24000;2000;2025-02-28",
                    "FK;secret;INVEST;EXACT;2025-01-02;500;IBAN text;-;-;0;-;-", "FU;key;2025-01-03;20;Partner;purpose;0", "FE;2025;2;1",
                )
                q.startsWith("INCOME;") -> listOf("IM;2026-03;4;1.1;2.9", "IT;4;2.9;2", "II;M:2026-03;9")
                q.startsWith("LOOKTHROUGH;HOLDING;") -> (1..1000).map { "LT;Holding $it;1;0.1" } + listOf("LF;IE00B4L5Y983;1000;FETCHED", "LS;IE00B4L5Y983;101", "LU;ABC", "LTOT;1000")
                q.startsWith("LOOKTHROUGH;REGION;") -> listOf("LT;EUROPE;100;100", "LTOT;100")
                else -> emptyList()
            }
        }
        var netWorth = "NW;1000;200;50;1150"
        override fun netWorthLine() = netWorth
        override fun wallets() = listOf(
            AssistantTools.WalletRow("BTC", null, 0.01, 600.0, 400.0),
            AssistantTools.WalletRow("IE00B4L5Y983", "iShares Core MSCI World", 2.0, 220.0, 200.0),
            AssistantTools.WalletRow("ETH", null, 0.0, 0.0, 50.0),
        )
        override fun transactions() = (1..80).map {
            AssistantTools.TxRow(it, LocalDate(2026, 1, 1).plusDays(it.toLong()), "crypto_purchase", if (it % 2 == 0) "BTC" else "ETH", 0.001, 50.0, description ?: "Buy $it")
        }
        override fun priceSpec() = "FX;USD;2025-01-01;0.9"
        override fun fundLines() = "FC;IE00B4L5Y983;COUNTRY;US;70"
        override fun returns() = AssistantTools.ReturnsRow(LocalDate(2024, 1, 2), 0.1234, 0.05, 0.2, null, laterThanFirstBuy = true)
        override fun goals() = listOf(AssistantTools.GoalRow("House; big", "NET", 25_000.0, 100_000.0, LocalDate(2030, 1, 1)))
        override fun fire() = listOf("FI;4;-;-;7;15;-;-;2;-;-;-;-", "FN;1000;12000;AUTO;12;300000;0.0033;500;AUTO;200;2043-02") +
            (1..12).map { "PJ;$it;1;1;1;1;-" }
    }

    private val source = FakeSource()

    @Test
    fun catalogueIsReadOnlyAndNamed() {
        assertEquals(16, AssistantTools.catalogue.size)
        assertEquals(AssistantTools.catalogue.size, AssistantTools.names().size)
        assertTrue(AssistantTools.catalogue.all { it.schema["type"].toString() == "\"object\"" })
    }

    @Test
    fun cashFlowsCarryTheirSumsAndNoSingleBankRow() {
        val year = AssistantTools.run("cash_flows", """{"year":2025}""", source)
        assertEquals("cash flows (2025)", year.label)
        // The month without a bank statement says nothing about income or savings.
        assertEquals(
            "sum of the months with bank data: income 4000, spend 1700, fees 2, cash 50, invested 1200, saved 1048 EUR",
            year.content.lines().first(),
        )
        assertFalse("FM;2024-12" in year.content)
        // The salary line names the payer, never the partner key (an IBAN when the bank row has one).
        assertTrue("FP;Employer;12;24000;2000;2025-02-28" in year.content, year.content)
        assertFalse("FK;" in year.content || "FU;" in year.content)
        // The notice promises the names of salary payers only: a friend who sent money stays out.
        assertTrue("FD;INCOME;Employer;24000" in year.content && "FD;INVEST;tr;1300" in year.content, year.content)
        assertFalse("Erika" in year.content, year.content)
        assertTrue("FM;2024-12" in AssistantTools.run("cash_flows", """{"year":null}""", source).content)
        assertEquals("no bank or card data in 2019", AssistantTools.run("cash_flows", """{"year":2019}""", source).content)
    }

    @Test
    fun noAccountNumberLeavesWithAToolResult() {
        val compact = "AT611904300234573201"
        val spaced = "AT61 1904 3002 3457 3201"
        // A bank row without a name shows its text as the partner and the merchant.
        source.merchants = listOf("MER;Miete $spaced;RENT;700;1;0")
        source.description = "Transfer to Erika ($compact), at61 IE00B4L5Y983 CORE MSCI WORLD"
        val rows = AssistantTools.run("transactions", """{"limit":1}""", source).content
        assertFalse("190430" in rows, rows)
        // The rest of the text stays, an ISIN too.
        assertTrue("Transfer to Erika ([IBAN]), at61 IE00B4L5Y983 CORE MSCI WORLD" in rows, rows)
        val spending = AssistantTools.run("spending", """{"month":"2026-05"}""", source).content
        assertTrue("MER;Miete [IBAN];RENT;700;1;0" in spending, spending)
        source.description = "Lohn NO9386011117947 / ${compact.lowercase()}"
        assertTrue("Lohn [IBAN] / [IBAN]" in AssistantTools.run("transactions", """{"limit":1}""", source).content)
        // Holdings are named by their ISIN.
        assertTrue("IE00B4L5Y983;iShares Core MSCI World" in AssistantTools.run("holdings", "{}", source).content)
    }

    @Test
    fun returnsGoalsAndFire() {
        assertEquals(
            listOf(
                "since 2024-01-02 (earlier days have no known prices)", "time-weighted 12.34 % in total, 5.00 % per year",
                "money-weighted (IRR) 20.00 % in total, unknown per year",
            ),
            AssistantTools.run("returns", "{}", source).content.lines(),
        )
        assertEquals("House, big;NET;25000;100000;25.0;2030-01-01", AssistantTools.run("goals", "{}", source).content.lines()[1])
        val fire = AssistantTools.run("fire", "{}", source).content
        assertEquals(listOf("PJ;5", "PJ;10"), fire.lines().filter { it.startsWith("PJ") }.map { it.split(';').take(2).joinToString(";") })
    }

    @Test
    fun toolsFormatTheCoresFigures() {
        assertTrue(AssistantTools.run("net_worth", "{}", source).content.endsWith("net worth 1150 EUR"))
        val holdings = AssistantTools.run("holdings", "{}", source).content.lines()
        assertEquals("BTC;;0.01;600;400", holdings[1])     // the largest value first, sold ETH left out
        assertEquals(3, holdings.size)
        val spending = AssistantTools.run("spending", """{"month":"2026-05"}""", source)
        assertEquals("spending (2026-05)", spending.label)
        assertTrue(spending.content.contains("CAT;GROCERIES;212.40;14"))
        assertEquals(10, spending.content.lines().count { it.startsWith("MER;") })   // top 10 merchants
        // The year's lines only; a warning of another year stays out, one without a year stays in.
        val tax = AssistantTools.run("tax_year", """{"year":2025}""", source).content
        assertTrue(tax.contains("TY;2025;") && tax.contains("TS;2025;") && tax.contains("TW;NOPRICE;ETH"))
        assertTrue(tax.contains("TW;UNCOVERED;ADA"))
        assertFalse(tax.contains("TY;2024") || tax.contains("TD;"))
        assertFalse(tax.contains("TW;NOPRICE;SOL") || tax.contains("TW;DEEMED;2024"))
        assertTrue(source.queries.contains("TAX;FX;USD;2025-01-01;0.9"))
        // A year without events keeps its own warnings; one with none is the plain answer.
        val warned = AssistantTools.run("tax_year", """{"year":2023}""", source).content
        assertTrue(warned.startsWith("no taxable events in 2023") && warned.contains("TW;INCOMPLETE;2023;2"), warned)
        assertFalse(warned.contains("TW;UNCOVERED"), warned)
        assertEquals("no taxable events in 2019", AssistantTools.run("tax_year", """{"year":2019}""", source).content)
        // The drill-down ids stay home.
        assertFalse(AssistantTools.run("income", "{}", source).content.contains("II;"))
        AssistantTools.run("look_through", """{"dimension":"region"}""", source)
        assertTrue(source.queries.contains("LOOKTHROUGH;REGION;FC;IE00B4L5Y983;COUNTRY;US;70"))
    }

    @Test
    fun euroFiguresGoOutAsCentsCoinAmountsKeepTheirDigits() {
        // The core's net worth fields carry six decimals: "134.326112" read as thousands in German.
        source.netWorth = "NW;134.326112;0.004;-0.001;134.329111"
        val nw = AssistantTools.run("net_worth", "{}", source).content
        assertTrue(nw.contains("tracked assets (wallets incl. cash) 134.33 EUR"), nw)
        assertTrue(nw.contains("other assets 0 EUR") && nw.contains("liabilities 0 EUR"), nw)
        assertTrue(nw.endsWith("net worth 134.33 EUR"), nw)
        // A coin amount keeps its digits; its EUR value is cents.
        val tx = AssistantTools.run("transactions", """{"limit":1}""", source).content.lines()[2]                       // "more" note, header, row
        assertTrue(tx.contains(";0.001;;;50;"), tx)
        assertTrue(AssistantLoop.systemPrompt("German", source.today, limited = false).contains("decimal point"))
    }

    @Test
    fun transactionsAreCappedAndFiltered() {
        val all = AssistantTools.run("transactions", """{"limit":500}""", source).content.lines()
        assertEquals(1 + AssistantTools.MAX_TRANSACTIONS + 1, all.size)          // "more" note, header, 50 rows
        // The note leads: a long result is cut at its end.
        assertTrue(all[0].endsWith("more not shown)") && all[1].startsWith("date;"))
        assertTrue(all[2].startsWith("2026-03-22;"))                              // newest first
        val btc = AssistantTools.run("transactions", """{"asset":"btc","from":"2026-03-01","to":"2026-03-10"}""", source).content.lines()
        assertTrue(btc.drop(1).all { it.contains(";BTC;") && it.startsWith("2026-03-") })
        assertEquals(1 + 5, btc.size)
    }

    /** Thousands of holdings are cut: what the answer needs to be read leads. */
    @Test
    fun theLookThroughTotalIsNotCutOff() {
        val out = AssistantTools.run("look_through", """{"dimension":"HOLDING"}""", source).content
        for (line in listOf("LTOT;1000", "LU;ABC", "LF;IE00B4L5Y983;1000;FETCHED", "LS;IE00B4L5Y983;101", "LT;Holding 1;")) assertTrue(line in out, line)
        assertTrue("LU;" in out.lines().first() && "LS;" in out.lines().first(), out.lines().first())
    }

    @Test
    fun aPastEmployersPayIsNotOfTheLastTwelveMonths() {
        val past = object : AssistantTools.ToolSource by source {
            override fun query(q: String) = if (q != "FLOWS") source.query(q) else listOf(
                "FM;2026-05;2000;900;2;50;500;0;548;1", "FP;a;Old Corp;30;30000;2500;2022-06-30", "FP;b;New Corp;12;24000;2000;2026-05-31",
            )
        }
        val lines = AssistantTools.run("cash_flows", "{}", past).content.lines()
        assertTrue("FP;New Corp;12;24000;2000;2026-05-31" in lines, lines.toString())
        assertFalse(lines.any { it.startsWith("FP;Old Corp") }, lines.toString())
        assertTrue(lines.any { "Old Corp" in it && "2022-06-30" in it })
    }

    private fun tx(currency: String, amount: Double, native: Double, type: TransactionType, to: String? = null, toAmount: Double? = null,
                   isCard: Boolean = false, from: String = "", tax: Double = 0.0) = Transaction(
        transactionId = 1, description = "text", walletId = 0, date = LocalDateTime(2026, 5, 1, 10, 0), currencyType = currency, amount = amount,
        nativeAmount = native, transactionType = type, toCurrency = to, toAmount = toAmount, isCard = isCard, source = from, fundTax = tax,
    )

    /** The model reads the rows the list shows: both sides, the sign of money spent, no value where none is known. */
    @Test
    fun transactionsReadLikeTheList() {
        val rows = listOf(
            tx("EUR", -99.0, 99.0, TransactionType.viban_purchase, "BTC", 0.002),
            tx("ETH", 1.5, 0.0, TransactionType.STRING, "BTC", 0.1),
            tx("BTC", -0.3, 0.0, TransactionType.crypto_withdrawal),
            tx("EUR", 12.5, 12.5, TransactionType.STRING, isCard = true, from = "curve"),
            tx("IE00B4L5Y983", 0.0, 0.0, TransactionType.STRING, tax = 68.75),
        ).map(::txRowOf)
        val live = object : AssistantTools.ToolSource by source { override fun transactions() = rows }
        val btc = AssistantTools.run("transactions", """{"asset":"BTC"}""", live).content.lines().drop(1)
        assertEquals(3, btc.size, btc.toString())
        assertTrue(btc.any { "swap" in it && "-0.1;BTC" in it }, btc.toString())
        assertTrue(btc.any { it.contains("0.002;BTC") && "-0.002" !in it }, btc.toString())
        assertTrue(btc.single { "withdrawal" in it }.contains(";unknown;"), btc.toString())
        assertEquals(listOf(-12.5, -12.5), rows[3].let { listOf(it.amount, it.native) })
        assertEquals(-68.75, rows[4].native)
        assertEquals(-99.0, rows[0].native)
    }

    @Test
    fun badArgumentsBecomeErrorResults() {
        assertTrue(AssistantTools.run("spending", "{}", source).isError)
        assertTrue(AssistantTools.run("spending", """{"month":"May"}""", source).isError)
        assertTrue(AssistantTools.run("look_through", """{"dimension":"planet"}""", source).isError)
        assertTrue(AssistantTools.run("delete_everything", "{}", source).isError)
        assertTrue(AssistantTools.run("transactions", """{"from":"yesterday"}""", source).isError)
    }

    private fun ask(
        script: (round: Int, allowTools: Boolean, messages: List<Message>) -> Turn,
        context: () -> String = { "facts" },
        onUsed: (AssistantLoop.Used) -> Unit = {},
        history: List<Message> = emptyList(),
        contextTokens: Int? = null,
    ): AssistantLoop.Outcome {
        var round = 0
        return AssistantLoop.ask(
            question = "How much did I spend in May?",
            history = history,
            contextTokens = contextTokens,
            send = { _, messages, _, allow -> script(round++, allow, messages) },
            run = { call -> AssistantTools.run(call.name, call.arguments, source) },
            context = context,
            language = "English",
            today = source.today,
            onUsed = onUsed,
        )
    }

    @Test
    fun everyLookupIsReportedWhileTheAnswerRuns() {
        val seen = mutableListOf<String>()
        val outcome = ask(
            { round, _, _ ->
                // The running answer already shows the first lookup when the second round starts.
                if (round == 1) assertEquals(listOf("spending (2026-05)"), seen)
                if (round == 0) {
                    Turn.Calls("", listOf(ToolCall("c1", "spending", """{"month":"2026-05"}""")))
                } else {
                    Turn.Answer("292.40 EUR.")
                }
            },
            onUsed = { seen += it.label },
        )
        assertEquals(outcome.used.map { it.label }, seen)
        // The limited mode reports its fixed summary the same way.
        val limitedSeen = mutableListOf<String>()
        ask({ round, _, _ -> if (round == 0) Turn.Failed("tools are not supported") else Turn.Answer("ok") }, onUsed = { limitedSeen += it.label })
        assertEquals(listOf("summary"), limitedSeen)
    }

    @Test
    fun toolRoundThenAnswer() {
        val outcome = ask({ round, _, messages ->
            if (round == 0) {
                Turn.Calls("", listOf(ToolCall("c1", "spending", """{"month":"2026-05"}""")))
            } else {
                // The result went back to the model.
                val results = messages.last() as Message.Results
                assertTrue(results.results.single().content.contains("GROCERIES"))
                Turn.Answer("292.40 EUR, mostly groceries.")
            }
        }) as AssistantLoop.Outcome.Answer
        assertEquals("292.40 EUR, mostly groceries.", outcome.text)
        assertEquals(listOf("spending (2026-05)"), outcome.used.map { it.label })
        assertEquals(4, outcome.messages.size)   // question, calls, results, answer
        assertEquals(null, outcome.limit)
    }

    @Test
    fun aModelThatKeepsCallingHitsTheRoundLimitAndMustAnswer() {
        var sawNoTools = false
        val outcome = ask({ _, allow, _ ->
            if (!allow) {
                sawNoTools = true
                Turn.Answer("with what I have")
            } else {
                Turn.Calls("", listOf(ToolCall("c", "net_worth", "{}")))
            }
        }) as AssistantLoop.Outcome.Answer
        assertTrue(sawNoTools)
        assertEquals(AssistantLoop.Limit.ROUNDS, outcome.limit)
        assertEquals(AssistantLoop.MAX_ROUNDS, outcome.used.size)
    }

    @Test
    fun aModelThatNeverStopsFails() {
        val outcome = ask({ _, _, _ -> Turn.Calls("", listOf(ToolCall("c", "net_worth", "{}"))) })
        assertTrue(outcome is AssistantLoop.Outcome.Failed)
    }

    @Test
    fun tooManyCallsInOneRound() {
        val outcome = ask({ round, _, _ ->
            if (round == 0) Turn.Calls("", (1..25).map { ToolCall("c$it", "net_worth", "{}") }) else Turn.Answer("ok")
        }) as AssistantLoop.Outcome.Answer
        assertEquals(AssistantLoop.Limit.CALLS, outcome.limit)
        assertEquals(AssistantLoop.MAX_CALLS, outcome.used.size)
    }

    @Test
    fun aServerWithoutToolsGetsTheFixedSummary() {
        val outcome = ask({ round, allow, messages ->
            if (round == 0) {
                Turn.Failed("tools are not supported by this model")
            } else {
                assertFalse(allow)
                assertTrue((messages.last() as Message.User).text.contains("The figures:\nfacts"))
                Turn.Answer("About 290 EUR.")
            }
        }) as AssistantLoop.Outcome.Answer
        assertTrue(outcome.limited)
        assertEquals(listOf("summary"), outcome.used.map { it.label })
    }

    @Test
    fun otherFailuresAndRefusals() {
        val failed = ask({ _, _, _ -> Turn.Failed("HTTP 502") }) as AssistantLoop.Outcome.Failed
        assertEquals("HTTP 502", failed.reason)
        assertFalse(failed.refused)
        assertTrue((ask({ _, _, _ -> Turn.Refused }) as AssistantLoop.Outcome.Failed).refused)
        assertTrue(AssistantLoop.systemPrompt("German", source.today, limited = false).endsWith("Write in German."))
    }

    @Test
    fun historyKeepsTheNewestWholeTurnsWithinTheBudget() {
        fun turn(q: String, size: Int) = listOf(
            Message.User(q),
            Message.Assistant("", listOf(ToolCall("c", "t", "{}"))),
            Message.Results(listOf(ToolResult("c", "t", "x".repeat(size)))),
            Message.Assistant("answer"),
        )
        val all = turn("q1", 500) + turn("q2", 500) + turn("q3", 500)
        val kept = AssistantLoop.trimHistory(all, budget = 1_200)
        assertEquals(Message.User("q2"), kept.first())
        assertEquals(8, kept.size)
        assertEquals(all, AssistantLoop.trimHistory(all, budget = 10_000))
        // The newest turn stays even when it alone is over the budget.
        assertEquals(turn("q3", 500), AssistantLoop.trimHistory(all, budget = 10))
    }

    /** What [messages] cost a real model, as measured: tables 1.06 characters per token, prose 4.5; 1389 for the tools, 129 for the system prompt. */
    private fun measuredTokens(messages: List<Message>): Int = 1389 + 129 + messages.sumOf { m ->
        when (m) {
            is Message.User -> m.text.length / 4.5 + 5
            is Message.Assistant -> m.text.length / 4.5 + 5 + m.calls.sumOf { (it.name.length + it.arguments.length) / 2.0 + 20 }
            is Message.Results -> m.results.sumOf { it.content.length / 1.06 + 5 }
        }
    }.toInt()

    private fun longChat() = (1..12).flatMap { i ->
        listOf(
            Message.User("question $i"),
            Message.Assistant("", listOf(ToolCall("h$i", "transactions", "{}"))),
            Message.Results(listOf(ToolResult("h$i", "transactions", "2026-05-01;12.34\n".repeat(200)))),
            Message.Assistant("answer $i"),
        )
    }

    @Test
    fun noRequestIsLongerThanTheModelCanRead() {
        for (context in listOf(4_096, 8_192, 32_768)) {
            var longest = 0
            var lookups = 0
            val outcome = ask(
                { _, allow, messages ->
                    longest = maxOf(longest, measuredTokens(messages))
                    if (allow) {
                        Turn.Calls("", (1..3).map { ToolCall("c$it", "transactions", "{}") })
                    } else {
                        lookups = messages.takeLastWhile { it !is Message.User }.filterIsInstance<Message.Results>().sumOf { it.results.count { r -> !r.isError } }
                        Turn.Answer("ok")
                    }
                },
                history = longChat(),
                contextTokens = context,
            )
            // A quarter stays for the answer, at most what the app asks for.
            assertTrue(longest <= context - minOf(4_096, context / 4), "$longest tokens sent to a model that reads $context")
            assertTrue(outcome is AssistantLoop.Outcome.Answer, "$context: $outcome")
            assertTrue(outcome.forgotEarlier, "$context")
            assertTrue(lookups > 0, "$context: nothing was looked up")
        }
    }

    /** Twelve months asked at once: a share for each would be too little for any. */
    @Test
    fun aSmallModelStillGetsTheLookupsThatFit() {
        var longest = 0
        val outcome = ask(
            { _, allow, messages ->
                longest = maxOf(longest, measuredTokens(messages))
                if (allow) Turn.Calls("", (1..12).map { ToolCall("c$it", "spending", """{"month":"2026-05"}""") }) else Turn.Answer("ok")
            },
            contextTokens = 4_096,
        ) as AssistantLoop.Outcome.Answer
        assertTrue(outcome.used.isNotEmpty(), "nothing was looked up")
        assertEquals(AssistantLoop.Limit.RESULTS, outcome.limit)
        assertTrue(longest <= 4_096 - 1_024, "$longest")
    }

    @Test
    fun anUnknownContextSizeChangesNothing() {
        val sent = mutableListOf<Int>()
        val outcome = ask(
            { _, allow, messages ->
                sent += messages.size
                if (allow) Turn.Calls("", (1..3).map { ToolCall("c$it", "transactions", "{}") }) else Turn.Answer("ok")
            },
            history = longChat(),
        ) as AssistantLoop.Outcome.Answer
        assertEquals(longChat().size + 1, sent.first())
        assertEquals(AssistantLoop.Limit.RESULTS, outcome.limit)
        assertFalse(outcome.forgotEarlier)
        val results = outcome.messages.drop(longChat().size).filterIsInstance<Message.Results>().flatMap { it.results }.filter { !it.isError }
        assertTrue(results.sumOf { it.content.length } in AssistantLoop.MAX_RESULT_TOTAL - 200..AssistantLoop.MAX_RESULT_TOTAL + 200)
    }

    @Test
    fun aLargeContextLeavesTheFixedLimits() {
        fun run(context: Int?) = ask(
            { round, _, _ -> if (round < 3) Turn.Calls("", listOf(ToolCall("c", "transactions", "{}"))) else Turn.Answer("ok") },
            history = longChat(),
            contextTokens = context,
        ).messages
        assertEquals(run(null), run(163_840))
    }

    @Test
    fun theTaxAnswerCarriesTheCombinedEstimateAndPaymentsInCoins() {
        val tax = AssistantTools.run("tax_year", """{"year":2025}""", source).content
        assertTrue("TC;2025;110;2;30.75;0" in tax, tax)
        // Every line kind that goes out is explained.
        val legend = tax.lines().first()
        for (kind in tax.lines().drop(1).map { it.substringBefore(';') }.toSet()) assertTrue("$kind;" in legend, "$kind: $legend")
        val paid = AssistantTools.run("tax_year", """{"year":2022}""", source).content
        assertTrue("TOI;2022;300" in paid && "no taxable events" !in paid, paid)
    }

    @Test
    fun anEmptyOptionalArgumentIsNoFilterAndAnUnknownCategoryIsAnError() {
        val rows = AssistantTools.run("transactions", """{"asset":"","contains":" ","from":"","limit":3}""", source)
        assertTrue(!rows.isError && "Buy 80" in rows.content, rows.content)
        val history = AssistantTools.run("spending_history", """{"category":"RESTAURANTS"}""", source)
        assertTrue(history.isError && "DINING" in history.content, history.content)
        assertFalse(AssistantTools.run("spending_history", """{"category":"dining"}""", source).isError)
    }

    @Test
    fun aLongResultIsCutAtALineEnd() {
        val text = (1..2000).joinToString("\n") { "IM;2020-01;0.0123" }
        val cut = AssistantTools.cap(text)
        assertTrue(cut.length < text.length)
        assertTrue(cut.lines().dropLast(1).all { it == "IM;2020-01;0.0123" }, cut.takeLast(60))
        assertTrue(cut.lines().last().startsWith("(truncated"))
        assertEquals("short", AssistantTools.cap("short"))
    }
}
