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

        val trades = fetchAll(KrakenApi.TRADES_PATH, source.cursor, source.backfill?.end, key, withLedgers = true, KrakenApi::parseTrades)
        if (trades.rows.isNotEmpty()) {
            val n = SyncStore.appendRows(tradesFile, KrakenApi.TRADES_HEADER, trades.rows.sortedBy { it.first }.map { it.second })
            if (n > 0) changed += tradesFile
            added += n
        }
        if (trades.error != null) return Result(added, changed, trades.error)

        val ledger = fetchAll(KrakenApi.LEDGERS_PATH, source.cursor2, source.backfill2?.end, key, withLedgers = false, KrakenApi::parseLedger)
        if (ledger.rows.isNotEmpty()) {
            val n = SyncStore.appendRows(ledgerFile, KrakenApi.LEDGER_HEADER, ledger.rows.sortedBy { it.first }.map { it.second })
            if (n > 0) changed += ledgerFile
            added += n
        }
        SyncStore.update(source.id) {
            val (cursor, backfill) = advance(it.cursor, it.backfill, trades)
            val (cursor2, backfill2) = advance(it.cursor2, it.backfill2, ledger)
            it.copy(cursor = cursor, backfill = backfill, cursor2 = cursor2, backfill2 = backfill2)
        }
        FileLog.i(TAG, "Kraken sync: $added new row(s)")
        return Result(added, changed, ledger.error)
    }

    /** One fetch: [complete] = every row of the window; [capped] = stopped at [MAX_PAGES] (the newest rows only). */
    internal class Fetched(
        val rows: List<Pair<Double, String>>,
        val complete: Boolean,
        val error: String?,
        val capped: Boolean = false,
    )

    /**
     * The cursor and backfill after [fetched] (pure, JVM-tested). A complete
     * pass moves the cursor to its newest row (or a finished backfill's
     * top); a capped pass leaves the cursor and continues below its oldest
     * row next time, so a long history is fetched once, not again each sync.
     */
    internal fun advance(cursor: Long, backfill: SyncStore.Backfill?, fetched: Fetched): Pair<Long, SyncStore.Backfill?> {
        val newest = fetched.rows.maxOfOrNull { it.first }?.toLong() ?: 0L
        return when {
            fetched.complete -> maxOf(cursor, newest, backfill?.top ?: 0L) to null
            fetched.capped && fetched.rows.isNotEmpty() -> {
                // Inclusive end at the oldest row's second: rows sharing it are re-read, the files skip them.
                val oldest = kotlin.math.ceil(fetched.rows.minOf { it.first }).toLong()
                cursor to SyncStore.Backfill(end = oldest, top = backfill?.top ?: newest)
            }
            else -> cursor to backfill
        }
    }

    /** Every row after [since] up to [end] (epoch s; one second of overlap, the files skip known ids). */
    private fun fetchAll(
        path: String,
        since: Long,
        end: Long?,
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
            val text = post(path, key, start, end, ofs, withLedgers)
                ?: return Fetched(rows, false, "network")
            when (val reply = parse(text)) {
                is KrakenApi.Reply.Error -> {
                    if (reply.rateLimited && !rateWaited) {
                        rateWaited = true
                        Thread.sleep(RATE_WAIT_MS)
                        return@repeat
                    }
                    FileLog.w(TAG, "Kraken: ${reply.errors.joinToString()}")
                    return Fetched(rows, false, if (reply.badKey) "key" else reply.errors.firstOrNull())
                }
                is KrakenApi.Reply.Ok -> {
                    rows += reply.page.rows
                    ofs += reply.page.rows.size
                    if (reply.page.rows.size < PAGE || ofs >= reply.page.count) return Fetched(rows, true, null)
                }
            }
        }
        // Not an error: the next sync continues below the oldest row fetched.
        FileLog.i(TAG, "Kraken: $MAX_PAGES pages fetched, the rest follows on the next sync")
        return Fetched(rows, false, null, capped = true)
    }

    private fun post(path: String, key: SyncStore.KrakenKey, start: Long?, end: Long?, ofs: Int, withLedgers: Boolean): String? {
        val nonce = System.currentTimeMillis().toString()
        val body = KrakenApi.body(nonce, start, ofs, withLedgers, end)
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
