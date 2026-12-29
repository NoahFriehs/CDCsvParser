package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Reply
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlmSummaryTest {

    private fun body(r: LlmSummary.Request): JsonObject = Json.parseToJsonElement(r.body).jsonObject

    private val facts = LlmSummary.Facts(
        month = "November 2026",
        spentEur = 476.65,
        payments = 6,
        previousSpentEur = 368.8,
        categories = listOf("Groceries" to 396.67, "Dining" to 66.99),
        budgets = listOf(Triple("Groceries", 396.67, 400.0)),
        pnlEur = -669.24,
        investedEur = 180.0,
        rewards = 0,
        rewardsEur = 0.0,
        movers = listOf("BTC" to -0.2117),
    )

    @Test
    fun promptCarriesOnlyTheAggregates() {
        assertEquals(
            """
            Month: November 2026
            Spending (card and bank): 476.65 EUR in 6 payments (previous month 368.80 EUR)
            Top categories: Groceries 396.67 EUR, Dining 66.99 EUR
            Budgets: Groceries 396.67 EUR of 400.00 EUR
            Portfolio profit in the month: -669.24 EUR
            Money invested (crypto, ETFs and stocks): 180.00 EUR
            Rewards: 0 worth 0.00 EUR at today's price
            Biggest price moves: BTC -21.17 %
            """.trimIndent(),
            LlmSummary.userPrompt(facts),
        )
        assertTrue(LlmSummary.systemPrompt("German").endsWith("Write in German."))
    }

    @Test
    fun localRequestIsOpenAiCompatible() {
        val r = LlmSummary.request(
            LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.20:11434/v1/", "qwen3:8b", ""),
            "sys",
            "user",
        ).getOrThrow()
        assertEquals("http://192.168.1.20:11434/v1/chat/completions", r.url)
        assertNull(r.headers["authorization"])
        val b = body(r)
        assertEquals("qwen3:8b", b["model"]!!.jsonPrimitive.content)
        val messages = b["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("user", messages[1].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("false", b["stream"]!!.jsonPrimitive.content)

        val keyed = LlmSummary.request(
            LlmSummary.Endpoint(Provider.LOCAL, "https://llm.example.com/v1/chat/completions", "m", "k"),
            "s",
            "u",
        ).getOrThrow()
        assertEquals("https://llm.example.com/v1/chat/completions", keyed.url)
        assertEquals("Bearer k", keyed.headers["authorization"])
    }

    @Test
    fun anthropicRequestUsesTheMessagesApi() {
        val r = LlmSummary.request(
            LlmSummary.Endpoint(Provider.ANTHROPIC, "", "claude-opus-5-5", "sk"),
            "sys",
            "user",
        ).getOrThrow()
        assertEquals("https://api.anthropic.com/v1/messages", r.url)
        assertEquals("sk", r.headers["x-api-key"])
        assertEquals("2023-06-01", r.headers["anthropic-version"])
        assertEquals("server-side-fallback-2026-07-01", r.headers["anthropic-beta"])
        val b = body(r)
        assertEquals("sys", b["system"]!!.jsonPrimitive.content)
        assertEquals("low", b["output_config"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertEquals("default", b["fallbacks"]!!.jsonPrimitive.content)
        assertNull(b["thinking"])

        // A proxy or an older model gets neither fallbacks nor effort.
        val proxied = LlmSummary.request(
            LlmSummary.Endpoint(Provider.ANTHROPIC, "https://proxy.example.com/v1", "claude-haiku-4-5", "sk"),
            "s",
            "u",
        ).getOrThrow()
        assertEquals("https://proxy.example.com/v1/messages", proxied.url)
        assertNull(proxied.headers["anthropic-beta"])
        assertNull(body(proxied)["fallbacks"])
        assertNull(body(proxied)["output_config"])
    }

    @Test
    fun unusableEndpointsAreRefused() {
        fun fails(e: LlmSummary.Endpoint) = assertTrue(LlmSummary.request(e, "s", "u").isFailure)
        fails(LlmSummary.Endpoint(Provider.LOCAL, "", "m", ""))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.2:8080/v1", "", ""))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://llm.example.com/v1", "m", "k"))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "ftp://192.168.1.2/v1", "m", ""))
        fails(LlmSummary.Endpoint(Provider.ANTHROPIC, "", "claude-opus-5-5", ""))
        fails(LlmSummary.Endpoint(Provider.ANTHROPIC, "http://api.anthropic.com", "claude-opus-5-5", "sk"))
        // Credentials would turn `lan` into the host the check sees.
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://lan:pw@llm.example.com/v1", "m", ""))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.2:8080/v1?x=1", "m", ""))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.2:70000/v1", "m", ""))
        fails(LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.2:/v1", "m", ""))
    }

    @Test
    fun pastedServerUrlsReduceToTheChatEndpoint() {
        fun url(base: String) =
            LlmSummary.request(LlmSummary.Endpoint(Provider.LOCAL, base, "m", ""), "s", "u").getOrThrow().url
        assertEquals("http://192.168.1.2:8080/v1/chat/completions", url("http://192.168.1.2:8080/v1/models"))
        assertEquals("http://192.168.1.2:8080/v1/chat/completions", url("http://192.168.1.2:8080/v1/completions/"))
        assertEquals("http://llama:8080/chat/completions", url("http://llama:8080/health"))
        assertEquals("http://192.168.1.2:8080/V1/Chat/Completions", url("http://192.168.1.2:8080/V1/Chat/Completions"))
        assertEquals("http://nas.lan:8080/v1/chat/completions", url("nas.lan:8080/v1"))
        assertEquals("http://[fd12::1]:8080/v1/chat/completions", url("http://[fd12::1]:8080/v1"))
    }

    @Test
    fun localHostsAreThePrivateRanges() {
        listOf("localhost", "127.0.0.1", "10.0.0.5", "172.16.0.1", "172.31.255.1", "192.168.1.20",
            "100.101.102.103", "nas.local", "box.lan", "::1", "fd12::1", "fe80::1").forEach {
            assertTrue(LlmSummary.isLocalHost(it), it)
        }
        listOf("169.254.1.1", "llama", "nas.internal", "box.home.arpa", "febf::1").forEach {
            assertTrue(LlmSummary.isLocalHost(it), it)
        }
        listOf("8.8.8.8", "172.32.0.1", "192.169.1.1", "api.anthropic.com", "fdroid.org", "2001:db8::1",
            "10.evil.example", "fec0::1", "fe8x.example").forEach {
            assertFalse(LlmSummary.isLocalHost(it), it)
        }
        // A name may hold digits, but not end in a number.
        listOf("nas2", "2nas", "10-0-0-5.lan", "0xbox").forEach { assertTrue(LlmSummary.isLocalHost(it), it) }
        assertEquals("fd12::1", LlmSummary.hostOf("http://[fd12::1]:8080/v1"))
        assertEquals("box.lan", LlmSummary.hostOf("http://BOX.lan:1234"))
    }

    /** Resolvers read all of these as an address of the internet, some as another one than they look like. */
    @Test
    fun aNumberIsAnAddressNotANameOfTheNetwork() {
        fun target(url: String) = LlmSummary.target(LlmSummary.Endpoint(Provider.LOCAL, url, "m", "key"))
        for (host in listOf("134744072", "0x08080808", "0X08080808", "010.0.0.1", "10.0.0.010", "8.8.2056", "0x8.8.8.8", "8.8.8.0x8", "1.2.3.4.5",
            "134744072.", "10.0.0.256", "0x")) {
            assertFalse(LlmSummary.isLocalHost(host.lowercase()), host)
            for (scheme in listOf("http", "https")) assertTrue(target("$scheme://$host:8080/v1").isFailure, "$scheme $host")
        }
        // What the client would turn into digits first: percent signs and digits of other scripts.
        for (host in listOf("%31%33%34744072", "\uFF11\uFF13\uFF14744072")) assertTrue(target("http://$host/v1").isFailure, host)
        for (host in listOf("10.0.0.5", "0.0.0.0", "127.0.0.1", "100.101.102.103")) {
            assertEquals(host != "0.0.0.0", target("http://$host:8080/v1").isSuccess, host)
        }
        assertTrue(target("https://8.8.8.8/v1").isSuccess)
    }

    @Test
    fun anthropicRepliesAreRead() {
        assertEquals(
            Reply.Text("Hello there."),
            LlmSummary.parse(
                Provider.ANTHROPIC,
                200,
                """{"content":[{"type":"thinking","thinking":""},{"type":"text","text":"Hello "},{"type":"text","text":"there."}],"stop_reason":"end_turn"}""",
            ),
        )
        assertEquals(
            Reply.Refused,
            LlmSummary.parse(Provider.ANTHROPIC, 200, """{"content":[],"stop_reason":"refusal","stop_details":{"type":"refusal"}}"""),
        )
        assertEquals(
            Reply.Failed("invalid x-api-key"),
            LlmSummary.parse(
                Provider.ANTHROPIC,
                401,
                """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}""",
            ),
        )
        assertEquals(Reply.Failed("HTTP 502"), LlmSummary.parse(Provider.ANTHROPIC, 502, "<html>bad gateway</html>"))
        assertEquals(Reply.Failed("HTTP 200, not a JSON reply"), LlmSummary.parse(Provider.LOCAL, 200, "data: {\"choices\":[]}\n\ndata: [DONE]"))
    }

    @Test
    fun localRepliesAreReadWithoutTheirThinking() {
        assertEquals(
            Reply.Text("A calm month."),
            LlmSummary.parse(
                Provider.LOCAL,
                200,
                """{"choices":[{"message":{"role":"assistant","content":"<think>sums...</think>\n\nA calm month."},"finish_reason":"stop"}]}""",
            ),
        )
        // Some templates open the think block in the prompt, so only its end arrives.
        assertEquals("Done.", LlmSummary.stripThinking("plan...</think>Done.").trim())
        assertEquals(
            Reply.Failed("model 'x' not found"),
            LlmSummary.parse(Provider.LOCAL, 404, """{"error":"model 'x' not found"}"""),
        )
        assertEquals(
            Reply.Failed("empty answer"),
            LlmSummary.parse(Provider.LOCAL, 200, """{"choices":[{"message":{"content":"<think>x</think>"}}]}"""),
        )
    }

    @Test
    fun aKeyWithACharacterNoHeaderTakesIsRefusedWithoutNamingIt() {
        for (bad in listOf("sk-SECRET\u2013x", "\u200Bsk-SECRET", "sk SECRET")) {
            val target = LlmSummary.target(LlmSummary.Endpoint(LlmSummary.Provider.ANTHROPIC, "https://api.anthropic.com", "m", bad))
            assertEquals("bad key", target.exceptionOrNull()?.message)
        }
    }

    /** On the 5th, 180 EUR against a full month of 2100 EUR is no fall in spending. */
    @Test
    fun aRunningMonthAndLeftOutCoinsAreSaid() {
        val p = LlmSummary.userPrompt(facts.copy(runningUntil = "2026-11-05", leftOut = listOf("LUNA")))
        assertTrue("Month: November 2026 (still running, figures up to 2026-11-05)" in p, p)
        assertTrue("(the full previous month: 368.80 EUR - not comparable yet)" in p, p)
        assertTrue("Left out of invested and rewards for want of a price: LUNA" in p, p)
        assertTrue("Rewards: 0 worth 0.00 EUR at today's price" in p, p)
    }
}
