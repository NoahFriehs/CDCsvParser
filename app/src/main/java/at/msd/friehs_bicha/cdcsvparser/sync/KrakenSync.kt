package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * Pulls the Kraken trades and ledger since the last sync into the source's
 * history files. Blocking network - call on IO, never on the cpp-core thread.
 * Pages are spaced to stay under Kraken's call counter; a rate-limit reply
 * waits once, then the sync stops with what it has (the cursor only moves
 * after a complete pass, so the next sync fetches the rest).
 */
object KrakenSync {
    private const val TAG = "KrakenSync"
    private const val PAGE = 50
    private const val PAGE_GAP_MS = 3_000L
    private const val RATE_WAIT_MS = 30_000L
    private const val MAX_PAGES = 200

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // A redirect would carry the key to another host.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    data class Result(val added: Int, val changedFiles: List<String>, val error: String?)

    fun sync(source: SyncStore.Source): Result {
        val key = SyncStore.krakenKey() ?: return Result(0, emptyList(), "no key")
        val (tradesFile, ledgerFile) = source.files
        var added = 0
        val changed = mutableListOf<String>()

        val trades = fetchAll(KrakenApi.TRADES_PATH, source.cursor, key, withLedgers = true, KrakenApi::parseTrades)
        if (trades.rows.isNotEmpty()) {
            val n = SyncStore.appendRows(tradesFile, KrakenApi.TRADES_HEADER, trades.rows.sortedBy { it.first }.map { it.second })
            if (n > 0) changed += tradesFile
            added += n
        }
        if (trades.error != null) return Result(added, changed, trades.error)

        val ledger = fetchAll(KrakenApi.LEDGERS_PATH, source.cursor2, key, withLedgers = false, KrakenApi::parseLedger)
        if (ledger.rows.isNotEmpty()) {
            val n = SyncStore.appendRows(ledgerFile, KrakenApi.LEDGER_HEADER, ledger.rows.sortedBy { it.first }.map { it.second })
            if (n > 0) changed += ledgerFile
            added += n
        }
        SyncStore.update(source.id) {
            it.copy(
                cursor = if (trades.complete) maxOf(it.cursor, trades.newest) else it.cursor,
                cursor2 = if (ledger.complete) maxOf(it.cursor2, ledger.newest) else it.cursor2,
            )
        }
        FileLog.i(TAG, "Kraken sync: $added new row(s)")
        return Result(added, changed, ledger.error)
    }

    private class Fetched(val rows: List<Pair<Double, String>>, val complete: Boolean, val newest: Long, val error: String?)

    /** Every row after [since] (epoch s; one second of overlap, the files skip known ids). */
    private fun fetchAll(
        path: String,
        since: Long,
        key: SyncStore.KrakenKey,
        withLedgers: Boolean,
        parse: (String) -> KrakenApi.Reply,
    ): Fetched {
        val rows = ArrayList<Pair<Double, String>>()
        val start = if (since > 0) since - 1 else null
        var ofs = 0
        var rateWaited = false
        repeat(MAX_PAGES) {
            if (ofs > 0) Thread.sleep(PAGE_GAP_MS)
            val text = post(path, key, start, ofs, withLedgers)
                ?: return Fetched(rows, false, 0, "network")
            when (val reply = parse(text)) {
                is KrakenApi.Reply.Error -> {
                    if (reply.rateLimited && !rateWaited) {
                        rateWaited = true
                        Thread.sleep(RATE_WAIT_MS)
                        return@repeat
                    }
                    FileLog.w(TAG, "Kraken: ${reply.errors.joinToString()}")
                    return Fetched(rows, false, 0, if (reply.badKey) "key" else reply.errors.firstOrNull())
                }
                is KrakenApi.Reply.Ok -> {
                    rows += reply.page.rows
                    ofs += reply.page.rows.size
                    if (reply.page.rows.size < PAGE || ofs >= reply.page.count) {
                        val newest = rows.maxOfOrNull { it.first }?.toLong() ?: since
                        return Fetched(rows, true, newest, null)
                    }
                }
            }
        }
        return Fetched(rows, false, 0, "too many pages")
    }

    private fun post(path: String, key: SyncStore.KrakenKey, start: Long?, ofs: Int, withLedgers: Boolean): String? {
        val nonce = System.currentTimeMillis().toString()
        val body = KrakenApi.body(nonce, start, ofs, withLedgers)
        val request = Request.Builder()
            .url(KrakenApi.BASE + path)
            .header("API-Key", key.key)
            .header("API-Sign", KrakenApi.sign(path, nonce, body, key.secret))
            .post(body.toRequestBody(FORM))
            .build()
        return runCatching {
            client.newCall(request).execute().use { r -> if (r.code in 200..499) r.body.string() else null }
        }.onFailure { FileLog.w(TAG, "Kraken call failed: ${it.javaClass.simpleName}") }.getOrNull()
    }

    private val FORM = "application/x-www-form-urlencoded".toMediaType()
}
