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
 * waits, after [MAX_WAITS] of them the sync stops with what it has and the
 * next one continues below it.
 */
object KrakenSync {
    private const val TAG = "KrakenSync"
    private const val PAGE = 50
    private const val PAGE_GAP_MS = 3_000L
    private const val RATE_WAIT_MS = 30_000L
    /** Pages fetched before their rows and the progress are stored. */
    private const val SLICE_PAGES = 10
    /** Per list and sync; the rest follows on the next one. */
    private const val MAX_PAGES = 200
    private const val MAX_WAITS = 6

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // A redirect would carry the key to another host.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** [error] / [partial] are the codes the settings row shows translated (an unknown Kraken error as it came). */
    data class Result(val added: Int, val error: String?, val partial: String? = null)

    /** Older rows are still to fetch: the next sync continues below the oldest one. */
    const val PARTIAL_BACKFILL = "backfill"

    /** One signed call (path, form body, key) -> the reply, null = no connection; a test puts its own Kraken here. */
    internal var transport: (String, String, SyncStore.KrakenKey) -> String? = ::httpPost
    internal var pause: (Long) -> Unit = Thread::sleep

    fun sync(given: SyncStore.Source, stored: SyncStore.KrakenKey? = null): Result {
        val key = try {
            stored ?: SyncStore.krakenKey() ?: return Result(0, "no key")
        } catch (e: SyncStore.KeyBusyException) {
            return Result(0, "key busy")
        }
        val source = SyncStore.resumed(given)
        val (tradesFile, ledgerFile) = source.files

        val trades = pull(source.cursor, source.backfill, { cursor, end, ofs ->
            post(KrakenApi.TRADES_PATH, key, cursor, end, ofs, withLedgers = true)?.let(KrakenApi::parseTrades)
        }) { rows, cursor, backfill ->
            SyncStore.store(source.id, tradesFile, KrakenApi.TRADES_HEADER, rows).also {
                SyncStore.update(source.id) { it.copy(cursor = cursor, backfill = backfill) }
            }
        }
        // The call counter is used up: the ledger waits until the trades are through.
        if (trades.error != null || trades.partial != null) return trades

        val ledger = pull(source.cursor2, source.backfill2, { cursor, end, ofs ->
            post(KrakenApi.LEDGERS_PATH, key, cursor, end, ofs, withLedgers = false)?.let(KrakenApi::parseLedger)
        }) { rows, cursor, backfill ->
            SyncStore.store(source.id, ledgerFile, KrakenApi.LEDGER_HEADER, rows).also {
                SyncStore.update(source.id) { it.copy(cursor2 = cursor, backfill2 = backfill) }
            }
        }
        val added = trades.added + ledger.added
        FileLog.i(TAG, "Kraken sync: $added new row(s)")
        return ledger.copy(added = added)
    }

    /** One slice of a list, newest first: [complete] = every row of the window; [error] = why it stopped, null at the page limit. */
    internal class Fetched(val rows: List<Pair<Double, String>>, val complete: Boolean, val error: String?)

    /**
     * The cursor and backfill after [fetched] (pure, JVM-tested). A complete
     * pass moves the cursor to its newest row (or a finished backfill's
     * top); one that stopped early, for whatever reason, leaves the cursor
     * and continues below its oldest row next time, so a long history is
     * fetched once, not again each sync.
     */
    internal fun advance(cursor: Long, backfill: SyncStore.Backfill?, fetched: Fetched): Pair<Long, SyncStore.Backfill?> {
        val newest = fetched.rows.maxOfOrNull { it.first }?.toLong() ?: 0L
        return when {
            fetched.complete -> maxOf(cursor, newest, backfill?.top ?: 0L) to null
            fetched.rows.isNotEmpty() -> {
                // Inclusive end at the oldest row's second: rows sharing it are re-read, the files skip them.
                val oldest = kotlin.math.ceil(fetched.rows.minOf { it.first }).toLong()
                cursor to SyncStore.Backfill(end = oldest, top = backfill?.top ?: newest)
            }
            else -> cursor to backfill
        }
    }

    /**
     * Fetches a list in slices of [SLICE_PAGES] and [save]s each with its
     * progress: a kill, a dropped network or the rate limit costs one slice.
     * [page] = (cursor, end, offset) -> the reply, null = no connection.
     */
    private fun pull(
        cursor: Long,
        backfill: SyncStore.Backfill?,
        page: (Long, Long?, Int) -> KrakenApi.Reply?,
        save: (List<String>, Long, SyncStore.Backfill?) -> Int,
    ): Result {
        var at = cursor
        var rest = backfill
        var added = 0
        var pages = 0
        var waits = 0
        var slicePages = SLICE_PAGES

        fun slice(): Fetched {
            val rows = ArrayList<Pair<Double, String>>()
            val start = pages
            while (pages - start < slicePages && pages < MAX_PAGES) {
                if (pages > 0) pause(PAGE_GAP_MS)
                when (val reply = page(at, rest?.end, rows.size) ?: return Fetched(rows, false, "network")) {
                    is KrakenApi.Reply.Error -> {
                        if (reply.rateLimited && waits < MAX_WAITS) {
                            waits++
                            pause(RATE_WAIT_MS)
                            continue
                        }
                        FileLog.w(TAG, "Kraken: ${reply.errors.joinToString()}")
                        return Fetched(rows, false, reply.code)
                    }
                    is KrakenApi.Reply.Ok -> {
                        pages++
                        rows += reply.page.rows
                        if (reply.page.rows.size < PAGE || rows.size >= reply.page.count) return Fetched(rows, true, null)
                    }
                }
            }
            return Fetched(rows, false, null)
        }

        while (true) {
            val fetched = slice()
            val before = rest
            val (nextCursor, nextRest) = advance(at, rest, fetched)
            added += save(fetched.rows.sortedBy { it.first }.map { it.second }, nextCursor, nextRest)
            at = nextCursor
            rest = nextRest
            when {
                fetched.complete -> return Result(added, null)
                // The limit after some progress is no failure: the rest follows.
                fetched.error == KrakenApi.RATE && added > 0 -> return Result(added, null, PARTIAL_BACKFILL)
                fetched.error != null -> return Result(added, fetched.error)
                pages >= MAX_PAGES -> return Result(added, null, PARTIAL_BACKFILL)
                // A whole slice within one second: a longer one gets past it.
                rest == before -> slicePages *= 2
            }
        }
    }

    private fun post(path: String, key: SyncStore.KrakenKey, since: Long, end: Long?, ofs: Int, withLedgers: Boolean): String? {
        // One second of overlap: the files skip known ids.
        val start = if (since > 0) since - 1 else null
        return transport(path, KrakenApi.body(System.currentTimeMillis().toString(), start, ofs, withLedgers, end), key)
    }

    private fun httpPost(path: String, body: String, key: SyncStore.KrakenKey): String? {
        val nonce = body.substringAfter("nonce=").substringBefore('&')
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
