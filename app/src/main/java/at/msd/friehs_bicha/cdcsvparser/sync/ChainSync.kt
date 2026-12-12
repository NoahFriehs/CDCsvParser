package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Reads a watch-only source's transactions from the public explorers into
 * its history file. Only addresses leave the device: an extended key is
 * expanded here (receive + change chains, gap limit [GAP]). Calls are paced;
 * paging stops at the last synced block, the file skips known txids.
 * Blocking network - call on IO.
 */
object ChainSync {
    private const val TAG = "ChainSync"
    const val GAP = 20
    private const val MAX_ADDRESSES = 400
    private const val MEMPOOL = "https://mempool.space"
    private const val PACE_MS = 500L
    /** Waits after a rate-limit reply before the next try. */
    private val BACKOFF_MS = longArrayOf(10_000L, 30_000L)
    private const val BLOCKCHAIR_PACE_MS = 2_500L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** [partial] = the sync stopped at a bound and may miss rows: [PARTIAL_ADDRESSES] or [PARTIAL_LISTING]. */
    data class Result(val added: Int, val changedFiles: List<String>, val error: String?, val partial: String? = null)

    /** The key's scan reached [MAX_ADDRESSES] while addresses were still in use. */
    const val PARTIAL_ADDRESSES = "addresses"

    /** An address lists more transactions than the explorer pages out. */
    const val PARTIAL_LISTING = "listing"

    /** A key's scanned addresses, the used ones, and whether the address cap cut the scan. */
    internal data class Scan(val all: Set<String>, val used: Set<String>, val capped: Boolean = false)

    fun sync(source: SyncStore.Source): Result = try {
        when (source.kind) {
            SyncStore.Kind.BTC -> bitcoin(source)
            SyncStore.Kind.BCH -> bitcoinCash(source)
            SyncStore.Kind.ETH -> ethereum(source)
            SyncStore.Kind.KRAKEN -> Result(0, emptyList(), "not a chain source")
        }
    } catch (e: IllegalArgumentException) {
        Result(0, emptyList(), e.message ?: "bad address")
    } catch (e: ExplorerException) {
        Result(0, emptyList(), e.message)
    }

    private class ExplorerException(message: String) : Exception(message)

    /** The extended key of [address], or null for a plain address. */
    private fun extended(address: String, cashAddr: Boolean): ChainKeys.ExtendedKey? {
        val a = address.trim()
        return if (a.startsWith("xpub") || a.startsWith("ypub") || a.startsWith("zpub")) ChainKeys.parseExtended(a, cashAddr) else null
    }

    /**
     * Every address of [key] up to [GAP] unused ones past the last used, per
     * chain; [used] asks the explorer for a batch. Returns (all, used).
     */
    internal fun scan(key: ChainKeys.ExtendedKey, used: (List<String>) -> Set<String>): Scan {
        val all = LinkedHashSet<String>()
        val hits = HashSet<String>()
        var capped = false
        for (chain in 0..1) {
            val chainKey = ChainKeys.child(key, chain)
            var index = 0
            var lastUsed = -1
            while (index - lastUsed <= GAP && all.size < MAX_ADDRESSES) {
                val batch = (index until index + GAP).map { ChainKeys.addressOf(ChainKeys.child(chainKey, it)) }
                all += batch
                val found = used(batch)
                hits += found
                batch.forEachIndexed { i, a -> if (a in found) lastUsed = index + i }
                index += GAP
            }
            if (index - lastUsed <= GAP) capped = true
        }
        if (capped) FileLog.w(TAG, "Address scan stopped at $MAX_ADDRESSES addresses; later ones are not read")
        return Scan(all, hits, capped)
    }

    // ---- Bitcoin ------------------------------------------------------------------

    private fun bitcoin(source: SyncStore.Source): Result {
        val key = extended(source.address, cashAddr = false)
        val (own, used, capped) = if (key != null) {
            scan(key) { batch -> batch.filter { (count(it) ?: 0) > 0 }.toSet() }
        } else {
            setOf(ChainApi.btcKey(source.address)).let { Scan(it, it) }
        }
        val txs = LinkedHashMap<String, ChainApi.UtxoTx>()
        // Rows fetched before a failure are kept; the cursor stays, so the next sync fills the gap.
        val error = try {
            for (address in used) {
                var after: String? = null
                while (true) {
                    pace(PACE_MS)
                    val page = ChainApi.mempoolTxs(get(ChainApi.mempoolTxsUrl(MEMPOOL, address, after)))
                        ?: throw ExplorerException("mempool.space reply unreadable")
                    page.forEach { txs[it.txid] = it }
                    val oldest = page.lastOrNull()
                    // 25 per page; stop at the last synced block.
                    if (page.size < 25 || oldest == null || (oldest.time ?: 0) <= source.cursor) break
                    after = oldest.txid
                }
            }
            null
        } catch (e: ExplorerException) {
            e.message
        }
        val newest = if (error == null) txs.values.mapNotNull { it.time }.maxOrNull() else null
        return write(source, ChainApi.renderUtxo(txs.values, own, "BTC", source.label), newest)
            .copy(error = error, partial = PARTIAL_ADDRESSES.takeIf { capped })
    }

    private fun count(address: String): Int? {
        pace(PACE_MS)
        return ChainApi.mempoolTxCount(get(ChainApi.mempoolAddressUrl(MEMPOOL, address)))
    }

    // ---- Bitcoin Cash ---------------------------------------------------------------

    private fun bitcoinCash(source: SyncStore.Source): Result {
        val key = extended(source.address, cashAddr = true)
        val (own, used, capped) = if (key != null) {
            scan(key) { batch ->
                pace(BLOCKCHAIR_PACE_MS)
                val counts = ChainApi.blockchairCounts(get(ChainApi.blockchairAddressesUrl(batch)))
                    ?: throw ExplorerException("Blockchair reply unreadable")
                counts.filterValues { it > 0 }.keys
            }
        } else {
            setOf(ChainApi.bchKey(source.address)).let { Scan(it, it) }
        }
        val hashes = LinkedHashSet<String>()
        var listingCapped = false
        for (address in used) {
            var offset = 0
            while (true) {
                pace(BLOCKCHAIR_PACE_MS)
                val (page, total) = ChainApi.blockchairAddressTxs(get(ChainApi.blockchairAddressUrl(address, offset)), address)
                    ?: throw ExplorerException("Blockchair reply unreadable")
                hashes += page
                offset += page.size
                if (page.isEmpty() || offset >= total) break
                if (offset >= 1000) {
                    listingCapped = true
                    break
                }
            }
        }
        // Details 10 at a time; the file already holds the synced ones.
        val known = SyncStore.knownIds(source.files.first(), ChainApi::idOf)
        val txs = ArrayList<ChainApi.UtxoTx>()
        for (chunk in hashes.filter { it !in known }.chunked(10)) {
            pace(BLOCKCHAIR_PACE_MS)
            txs += ChainApi.blockchairTxs(get(ChainApi.blockchairTxsUrl(chunk))) ?: throw ExplorerException("Blockchair reply unreadable")
        }
        val partial = when {
            capped -> PARTIAL_ADDRESSES
            listingCapped -> PARTIAL_LISTING
            else -> null
        }
        return write(source, ChainApi.renderUtxo(txs, own, "BCH", source.label), txs.mapNotNull { it.time }.maxOrNull())
            .copy(partial = partial)
    }

    // ---- Ethereum ------------------------------------------------------------------

    private fun ethereum(source: SyncStore.Source): Result {
        val own = source.address.trim().lowercase()
        require(Regex("^0x[0-9a-f]{40}$").matches(own)) { "not an Ethereum address" }
        val rows = ArrayList<String>()
        // Per list: the newest block read and whether the page cap stopped it.
        val reached = HashMap<String, Pair<Long, Boolean>>()
        for (action in listOf("txlist", "tokentx", "txlistinternal")) {
            // The internal transfers keep their own cursor: a source synced before they were read starts them at block 0.
            val start = if (action == "txlistinternal") source.cursor2 else source.cursor
            var newest = start
            var page = 1
            var capped = false
            while (true) {
                if (page > 10) {
                    capped = true
                    break
                }
                pace(PACE_MS)
                val items = ChainApi.blockscoutRows(get(ChainApi.blockscoutUrl(action, own, start, page)))
                    ?: throw ExplorerException("Blockscout reply unreadable")
                rows += when (action) {
                    "txlist" -> ChainApi.renderEth(items, own)
                    "tokentx" -> ChainApi.renderTokens(items, own)
                    else -> ChainApi.renderInternal(items, own)
                }
                items.mapNotNull { it["blockNumber"]?.toString()?.trim('"')?.toLongOrNull() }.maxOrNull()?.let { newest = maxOf(newest, it) }
                if (items.size < 1000) break
                page++
            }
            reached[action] = newest to capped
        }
        val (internal, _) = reached.getValue("txlistinternal")
        if (internal > source.cursor2) SyncStore.update(source.id) { it.copy(cursor2 = maxOf(it.cursor2, internal)) }
        // A capped list resumes at its last block (inclusive, the file skips the overlap); the other list waits for it.
        val main = listOf("txlist", "tokentx").map(reached::getValue)
        val newestBlock = main.filter { it.second }.minOfOrNull { it.first } ?: main.maxOf { it.first }
        return write(source, rows, null, newestBlock)
    }

    // ---- common --------------------------------------------------------------------

    private fun write(source: SyncStore.Source, rows: List<String>, newestTime: Long?, newestBlock: Long? = null): Result {
        val file = source.files.first()
        val added = SyncStore.appendRows(file, ChainApi.HEADER, rows.sortedBy { it.substringBefore(',') }, ChainApi::idOf)
        val cursor = newestBlock ?: newestTime
        if (cursor != null) SyncStore.update(source.id) { it.copy(cursor = maxOf(it.cursor, cursor)) }
        FileLog.i(TAG, "${source.kind} sync: $added new row(s)")
        return Result(added, if (added > 0) listOf(file) else emptyList(), null)
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        // "rate" / "network" are the codes the settings row shows translated.
        var last = "rate"
        for (attempt in 0..BACKOFF_MS.size) {
            try {
                client.newCall(request).execute().use { r ->
                    if (r.isSuccessful) return r.body.string()
                    if (r.code != 429) throw ExplorerException("explorer HTTP ${r.code}")
                }
            } catch (e: IOException) {
                // A slow or dropped reply: the same patience as a rate limit.
                last = "network"
            }
            if (attempt < BACKOFF_MS.size) pace(BACKOFF_MS[attempt])
        }
        throw ExplorerException(last)
    }

    private fun pace(ms: Long) = Thread.sleep(ms)
}
