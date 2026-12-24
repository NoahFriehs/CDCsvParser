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
    /** Per chain (receive / change): one must not use up the other's share. */
    private const val MAX_ADDRESSES = 1000
    private const val MEMPOOL = "https://mempool.space"
    private const val PACE_MS = 500L
    /** Waits after a rate-limit reply before the next try. */
    private val BACKOFF_MS = longArrayOf(10_000L, 30_000L)
    private const val BLOCKCHAIR_PACE_MS = 2_500L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** [error] / [partial] are the codes the settings row shows translated; [partial] = what the sync left out. */
    data class Result(val added: Int, val error: String?, val partial: String? = null)

    /** The key's scan reached [MAX_ADDRESSES] while addresses were still in use. */
    const val PARTIAL_ADDRESSES = "addresses"

    /** The same for the change addresses: payments are left out, since their change is unknown. */
    const val PARTIAL_CHANGE = "change"

    /** No address of the key was ever used: probably not the key of the wallet's account. */
    const val PARTIAL_UNUSED = "unused"

    /** An address lists more transactions than the explorer pages out. */
    const val PARTIAL_LISTING = "listing"

    /** A key's scanned addresses, the used ones, and whether the cap cut the scan of either chain / the change chain. */
    internal data class Scan(
        val all: Set<String>,
        val used: Set<String>,
        val capped: Boolean = false,
        val changeCapped: Boolean = false,
    ) {
        val partial: String?
            get() = when {
                changeCapped -> PARTIAL_CHANGE
                capped -> PARTIAL_ADDRESSES
                used.isEmpty() -> PARTIAL_UNUSED
                else -> null
            }
    }

    fun sync(given: SyncStore.Source): Result = try {
        val source = SyncStore.resumed(given)
        when (source.kind) {
            SyncStore.Kind.BTC -> bitcoin(source)
            SyncStore.Kind.BCH -> bitcoinCash(source)
            SyncStore.Kind.ETH -> ethereum(source)
            SyncStore.Kind.KRAKEN -> Result(0, "not a chain source")
        }
    } catch (e: IllegalArgumentException) {
        Result(0, e.message ?: "bad address")
    } catch (e: ExplorerException) {
        Result(0, e.message)
    }

    internal class ExplorerException(message: String) : Exception(message)

    /** The extended key of [address], or null for a plain address. */
    private fun extended(address: String, cashAddr: Boolean): ChainKeys.ExtendedKey? {
        val a = address.trim()
        return if (a.startsWith("xpub") || a.startsWith("ypub") || a.startsWith("zpub")) ChainKeys.parseExtended(a, cashAddr) else null
    }

    /**
     * Every address of [key] up to [GAP] unused ones past the last used, per
     * chain; [used] asks the explorer for a batch.
     */
    internal fun scan(key: ChainKeys.ExtendedKey, max: Int = MAX_ADDRESSES, used: (List<String>) -> Set<String>): Scan {
        val all = LinkedHashSet<String>()
        val hits = HashSet<String>()
        val capped = booleanArrayOf(false, false)
        for (chain in 0..1) {
            val chainKey = ChainKeys.child(key, chain)
            var index = 0
            var lastUsed = -1
            while (index - lastUsed <= GAP && index < max) {
                val batch = (index until index + GAP).map { ChainKeys.addressOf(ChainKeys.child(chainKey, it)) }
                all += batch
                val found = used(batch)
                hits += found
                batch.forEachIndexed { i, a -> if (a in found) lastUsed = index + i }
                index += GAP
            }
            if (index - lastUsed <= GAP) capped[chain] = true
        }
        if (true in capped) FileLog.w(TAG, "Address scan stopped at $max addresses per chain; later ones are not read")
        return Scan(all, hits, true in capped, capped[1])
    }

    /**
     * [scan] for a Bitcoin key. Some wallets export a segwit account with
     * the plain xpub prefix: a key without a used legacy address is read as
     * the segwit type that has some.
     */
    internal fun scanBitcoin(key: ChainKeys.ExtendedKey, used: (List<String>) -> Set<String>): Scan {
        val asGiven = scan(key, used = used)
        if (asGiven.used.isNotEmpty() || key.script != ChainKeys.Script.P2PKH) return asGiven
        for (script in listOf(ChainKeys.Script.P2WPKH, ChainKeys.Script.P2SH_P2WPKH)) {
            val other = scan(key.copy(script = script), used = used)
            if (other.used.isNotEmpty()) return other
        }
        return asGiven
    }

    // ---- Bitcoin ------------------------------------------------------------------

    private fun bitcoin(source: SyncStore.Source): Result {
        val key = extended(source.address, cashAddr = false)
        val scan = if (key != null) {
            scanBitcoin(key) { batch -> batch.filter { count(it) > 0 }.toSet() }
        } else {
            setOf(ChainApi.btcKey(source.address)).let { Scan(it, it) }
        }
        val txs = LinkedHashMap<String, ChainApi.UtxoTx>()
        // Rows fetched before a failure are kept; the cursor stays, so the next sync fills the gap.
        val error = try {
            for (address in scan.used) {
                var after: String? = null
                while (true) {
                    pace(PACE_MS)
                    val page = ChainApi.mempoolTxs(get(ChainApi.mempoolTxsUrl(MEMPOOL, address, after)))
                        ?: unreadable("mempool.space")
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
        // With payments left out the cursor stays too: a later scan may know their change.
        val newest = if (error == null && !scan.changeCapped) txs.values.mapNotNull { it.time }.maxOrNull() else null
        val rows = ChainApi.renderUtxo(txs.values, scan.all, "BTC", source.label, scan.changeCapped)
        return Result(write(source, rows, newest), error, scan.partial)
    }

    /** An unreadable reply is a failure: "never used" would end the scan early. */
    private fun count(address: String): Int {
        pace(PACE_MS)
        return ChainApi.mempoolTxCount(get(ChainApi.mempoolAddressUrl(MEMPOOL, address))) ?: unreadable("mempool.space")
    }

    // ---- Bitcoin Cash ---------------------------------------------------------------

    private fun bitcoinCash(source: SyncStore.Source): Result {
        val key = extended(source.address, cashAddr = true)
        val scan = if (key != null) {
            scan(key) { batch ->
                pace(BLOCKCHAIR_PACE_MS)
                val counts = ChainApi.blockchairCounts(get(ChainApi.blockchairAddressesUrl(batch)))
                    ?: unreadable("Blockchair")
                counts.filterValues { it > 0 }.keys
            }
        } else {
            setOf(ChainApi.bchKey(source.address)).let { Scan(it, it) }
        }
        val hashes = LinkedHashSet<String>()
        var listingCapped = false
        for (address in scan.used) {
            var offset = 0
            while (true) {
                pace(BLOCKCHAIR_PACE_MS)
                val (page, total) = ChainApi.blockchairAddressTxs(get(ChainApi.blockchairAddressUrl(address, offset)), address)
                    ?: unreadable("Blockchair")
                hashes += page
                offset += page.size
                if (page.isEmpty() || offset >= total) break
                if (offset >= 1000) {
                    listingCapped = true
                    break
                }
            }
        }
        // Details 10 at a time, stored as they come: a failure costs one chunk. The file already holds the synced ones.
        val known = SyncStore.knownIds(source.files.first(), ChainApi::idOf)
        var added = 0
        var newest: Long? = null
        val error = try {
            for (chunk in hashes.filter { it !in known }.chunked(10)) {
                pace(BLOCKCHAIR_PACE_MS)
                val txs = ChainApi.blockchairTxs(get(ChainApi.blockchairTxsUrl(chunk))) ?: unreadable("Blockchair")
                added += write(source, ChainApi.renderUtxo(txs, scan.all, "BCH", source.label, scan.changeCapped), null)
                newest = listOfNotNull(newest, txs.mapNotNull { it.time }.maxOrNull()).maxOrNull()
            }
            null
        } catch (e: ExplorerException) {
            e.message
        }
        if (error == null) moveCursor(source, newest)
        return Result(added, error, scan.partial ?: PARTIAL_LISTING.takeIf { listingCapped })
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
                    ?: unreadable("Blockscout")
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
        // A capped list resumes at its last block (inclusive, the file skips the overlap); the other list waits for it.
        val main = listOf("txlist", "tokentx").map(reached::getValue)
        val newestBlock = main.filter { it.second }.minOfOrNull { it.first } ?: main.maxOf { it.first }
        val added = write(source, rows, newestBlock)
        // After the rows: a kill in between reads them again instead of losing them.
        val (internal, _) = reached.getValue("txlistinternal")
        if (internal > source.cursor2) SyncStore.update(source.id) { it.copy(cursor2 = maxOf(it.cursor2, internal)) }
        return Result(added, null)
    }

    // ---- common --------------------------------------------------------------------

    /** Stores [rows] and moves the cursor to [newest] (a block time or number); returns how many were new. */
    private fun write(source: SyncStore.Source, rows: List<String>, newest: Long?): Int {
        val sorted = rows.sortedBy { it.substringBefore(',') }
        val added = SyncStore.store(source.id, source.files.first(), ChainApi.HEADER, sorted, ChainApi::idOf)
        moveCursor(source, newest)
        FileLog.i(TAG, "${source.kind} sync: $added new row(s)")
        return added
    }

    private fun moveCursor(source: SyncStore.Source, newest: Long?) {
        if (newest != null) SyncStore.update(source.id) { it.copy(cursor = maxOf(it.cursor, newest)) }
    }

    private fun unreadable(host: String): Nothing {
        FileLog.w(TAG, "$host reply unreadable")
        throw ExplorerException("reply")
    }

    /** One GET and the pause between calls; a test puts its own explorer here. */
    internal var transport: (String) -> String = ::httpGet
    internal var pause: (Long) -> Unit = Thread::sleep

    private fun get(url: String): String = transport(url)

    private fun httpGet(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "application/json").get().build()
        // "rate" / "network" / "reply" are the codes the settings row shows translated.
        var last = "rate"
        for (attempt in 0..BACKOFF_MS.size) {
            try {
                client.newCall(request).execute().use { r ->
                    if (r.isSuccessful) return r.body.string()
                    if (r.code != 429) {
                        FileLog.w(TAG, "${request.url.host} answered HTTP ${r.code}")
                        throw ExplorerException("reply")
                    }
                }
            } catch (e: IOException) {
                // A slow or dropped reply: the same patience as a rate limit.
                last = "network"
            }
            if (attempt < BACKOFF_MS.size) pace(BACKOFF_MS[attempt])
        }
        throw ExplorerException(last)
    }

    private fun pace(ms: Long) = pause(ms)
}
