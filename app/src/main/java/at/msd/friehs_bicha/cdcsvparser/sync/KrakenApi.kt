package at.msd.friehs_bicha.cdcsvparser.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Kraken's private REST API as far as the sync reads it (pure, JVM-tested):
 * the request signature, the paged `TradesHistory` / `Ledgers` bodies, and
 * the replies rendered as the lines of Kraken's own CSV exports - the core's
 * Kraken mode books them, and a trade that also came in a CSV export
 * renders to the same row (the core skips it as a duplicate).
 */
object KrakenApi {

    const val BASE = "https://api.kraken.com"
    /** The error code of a used-up call counter. */
    const val RATE = "kraken-rate"

    const val TRADES_PATH = "/0/private/TradesHistory"
    const val LEDGERS_PATH = "/0/private/Ledgers"

    const val TRADES_HEADER =
        "\"txid\",\"ordertxid\",\"pair\",\"time\",\"type\",\"ordertype\",\"price\",\"cost\",\"fee\",\"vol\",\"margin\",\"misc\",\"ledgers\""
    const val LEDGER_HEADER =
        "\"txid\",\"refid\",\"time\",\"type\",\"subtype\",\"aclass\",\"asset\",\"amount\",\"fee\",\"balance\""

    private val json = Json { ignoreUnknownKeys = true }

    private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSS").withZone(ZoneOffset.UTC)

    /** API-Sign: HMAC-SHA512 of path + SHA-256(nonce + body) under the base64 secret. */
    fun sign(path: String, nonce: String, body: String, secretBase64: String): String {
        val sha = MessageDigest.getInstance("SHA-256").digest((nonce + body).toByteArray(Charsets.UTF_8))
        val mac = Mac.getInstance("HmacSHA512")
        mac.init(SecretKeySpec(Base64.getDecoder().decode(secretBase64.trim()), "HmacSHA512"))
        mac.update(path.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(mac.doFinal(sha))
    }

    /**
     * The form body of one page; [start] = exclusive lower bound, [end] =
     * inclusive upper bound (epoch seconds), [ofs] = the page offset.
     */
    fun body(nonce: String, start: Long?, ofs: Int, withLedgers: Boolean, end: Long? = null): String = buildList {
        add("nonce=$nonce")
        if (start != null) add("start=$start")
        if (end != null) add("end=$end")
        add("ofs=$ofs")
        if (withLedgers) add("ledgers=true")
    }.joinToString("&")

    data class Page(
        /** Rendered export lines with their epoch time, newest first as Kraken sends them. */
        val rows: List<Pair<Double, String>>,
        /** All rows matching the query (for paging). */
        val count: Int,
    )

    sealed interface Reply {
        data class Ok(val page: Page) : Reply
        /** Kraken's error list, e.g. "EAPI:Invalid key", "EAPI:Rate limit exceeded". */
        data class Error(val errors: List<String>) : Reply {
            val rateLimited: Boolean get() = errors.any { it.contains("Rate limit", ignoreCase = true) || it.contains("Throttled") }
            /** The code the settings row shows translated; an error without one comes as Kraken wrote it. */
            val code: String
                get() = when {
                    badKey -> "key"
                    rateLimited -> RATE
                    errors.any { it.contains("Invalid nonce") } -> "nonce"
                    else -> errors.firstOrNull() ?: "reply"
                }
            val badKey: Boolean get() = errors.any { it.contains("Invalid key") || it.contains("Invalid signature") || it.contains("Permission denied") }
        }
    }

    fun parseTrades(text: String): Reply = parse(text, "trades") { id, t ->
        val time = t.num("time") ?: return@parse null
        time to listOf(
            q(id), q(t.str("ordertxid")), q(t.str("pair")), q(TIME.format(instantOf(time))), q(t.str("type")),
            q(t.str("ordertype")), t.str("price"), t.str("cost"), t.str("fee"), t.str("vol"),
            t.str("margin") ?: "0", q(t.str("misc")), q((t["ledgers"] as? JsonArray)?.joinToString(",") { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }),
        ).joinToString(",")
    }

    fun parseLedger(text: String): Reply = parse(text, "ledger") { id, l ->
        val time = l.num("time") ?: return@parse null
        time to listOf(
            q(id), q(l.str("refid")), q(TIME.format(instantOf(time))), q(l.str("type")), q(l.str("subtype")),
            q(l.str("aclass")), q(l.str("asset")), l.str("amount"), l.str("fee") ?: "0", l.str("balance") ?: "0",
        ).joinToString(",")
    }

    private fun parse(text: String, key: String, render: (String, JsonObject) -> Pair<Double, String>?): Reply {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return Reply.Error(listOf("reply"))
        val errors = (root["error"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        if (errors.isNotEmpty()) return Reply.Error(errors)
        val result = root["result"] as? JsonObject ?: return Reply.Error(listOf("reply"))
        val items = result[key] as? JsonObject ?: JsonObject(emptyMap())
        val rows = items.mapNotNull { (id, v) -> (v as? JsonObject)?.let { render(id, it) } }
            .sortedByDescending { it.first }
        val count = (result["count"] as? JsonPrimitive)?.intOrNull ?: rows.size
        return Reply.Ok(Page(rows, count))
    }

    /** Kraken's times carry 4 decimals: rounded to 0.1 ms, so "...00.1234" stays 1234, not 1233. */
    private fun instantOf(epoch: Double): Instant {
        val tenths = Math.round(epoch * 10_000.0)
        return Instant.ofEpochSecond(Math.floorDiv(tenths, 10_000L), Math.floorMod(tenths, 10_000L) * 100_000L)
    }

    /** A quoted CSV field (quotes doubled). */
    private fun q(s: String?): String = "\"" + s.orEmpty().replace("\"", "\"\"") + "\""

    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(k: String): Double? = (this[k] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.toDoubleOrNull() }
}
