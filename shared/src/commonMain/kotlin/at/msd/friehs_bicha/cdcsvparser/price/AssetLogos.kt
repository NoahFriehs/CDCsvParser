package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import androidx.compose.ui.graphics.ImageBitmap
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.imageCodec
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImageCodec
import at.msd.friehs_bicha.cdcsvparser.util.LruMap
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.IO

/**
 * Coin logos for the list avatars: the URL from CoinGecko's market rows of
 * the coins the price chain already resolved, the image downloaded once
 * into `files/logos/<SYMBOL>.png` (64 px) and refreshed after 30 days.
 * Securities, fiat and coins without a logo keep the monogram; so does
 * every failure (no retry loop - the next pass tries again).
 */
object AssetLogos {
    private const val TAG = "AssetLogos"
    private const val DIR = "logos"
    private const val INDEX = "index.json"
    private const val SIZE_PX = 64
    const val REFRESH_MS = 30L * 24 * 60 * 60 * 1000

    private val codec: ImageCodec = imageCodec
    private val client = httpClient(httpEngine(), HttpTimeouts(10_000, 15_000, null), followRedirects = false)
    private val memory = LruMap<String, ImageBitmap>(64)
    private val misses = HashSet<String>()
    private val missesLock = SynchronizedObject()
    private val lock = Mutex()
    private val versionState = MutableStateFlow(0)

    /** Bumped when logos land or go: the avatars re-read. */
    val version: StateFlow<Int> = versionState

    /**
     * The symbols whose logo is missing or older than [REFRESH_MS]: coins
     * only (an ISIN, EUR and other fiat-looking codes keep the monogram).
     */
    fun due(symbols: Collection<String>, fetchedAt: Map<String, Long>, now: Long): List<String> =
        symbols.distinct().filter { symbol ->
            symbol.isNotBlank() && symbol != "EUR" && !Securities.isIsin(symbol) &&
                symbol.all { it.isLetterOrDigit() } &&
                (fetchedAt[symbol]?.let { now - it >= REFRESH_MS } ?: true)
        }

    private fun dir() = Path(AppDirs.filesDir, DIR)

    private fun fileOf(symbol: String) = Path(dir(), "$symbol.png")

    private fun nowMs() = Clock.System.now().toEpochMilliseconds()

    /**
     * The cached logo of [symbol]; null = none (the monogram). A symbol with
     * no live price by design is a namesake: a logo cached before it was
     * judged one shows another coin's brand. Reads the disk: call off the
     * main thread.
     */
    fun cached(symbol: String): ImageBitmap? {
        if (CryptoPricesCryptoCompare.noLivePrice(symbol)) return null
        memory.get(symbol)?.let { return it }
        synchronized(missesLock) { if (symbol in misses) return null }
        val file = fileOf(symbol)
        val bitmap = if (file.isFile) runCatching { codec.decode(file.readBytes()) }.getOrNull() else null
        if (bitmap == null) {
            synchronized(missesLock) { misses.add(symbol) }
            return null
        }
        return bitmap.also { memory.put(symbol, it) }
    }

    /** Fetches the missing / stale logos of [symbols]: at most one markets call per pass. */
    suspend fun refresh(symbols: Collection<String>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val epoch = WipeEpoch.current()
            val index = readIndex()
            val (namesakes, coins) = symbols.partition { CryptoPricesCryptoCompare.noLivePrice(it) }
            // Drop a namesake's stale file; it is fetched again if the ruling expires.
            val purged = namesakes.filter { it in index || fileOf(it).isFile }
            purged.forEach {
                index.remove(it)
                fileOf(it).delete()
                memory.remove(it)
            }
            if (purged.isNotEmpty()) {
                writeIndex(index)
                FileLog.d(TAG, "${purged.size} namesake logo(s) dropped")
            }
            val wanted = due(coins, index, nowMs())
            if (wanted.isEmpty()) return@withLock
            val provider = AssetValue.getInstance().priceProvider as? CryptoPricesCryptoCompare ?: return@withLock
            val urls = provider.fetchLogoUrls(wanted) ?: return@withLock
            var landed = 0
            for ((symbol, url) in urls) {
                val png = download(url)?.let { codec.scaledPng(it, SIZE_PX) } ?: continue
                // Deleted meanwhile: nothing of before the wipe comes back.
                if (WipeEpoch.current() != epoch) return@withLock
                runCatching {
                    dir().mkdirs()
                    fileOf(symbol).writeAtomic(png)
                }.onSuccess {
                    index[symbol] = nowMs()
                    memory.remove(symbol)
                    synchronized(missesLock) { misses.remove(symbol) }
                    landed++
                }
            }
            if (landed > 0 && WipeEpoch.current() == epoch) {
                writeIndex(index)
                versionState.value++
                FileLog.d(TAG, "$landed logo(s) cached")
            }
        }
    }

    /** Removes every cached logo (delete all data, delete price caches). */
    fun wipe() {
        dir().deleteRecursively()
        memory.clear()
        synchronized(missesLock) { misses.clear() }
        versionState.value++
    }

    private suspend fun download(url: String): ByteArray? = runCatching {
        val response = client.get(url)
        if (response.status.value != 200) null else response.bodyAsBytes()
    }.getOrNull()

    private fun readIndex(): MutableMap<String, Long> {
        val file = Path(dir(), INDEX)
        val out = HashMap<String, Long>()
        if (!file.isFile) return out
        runCatching {
            Json.parseToJsonElement(file.readText()).jsonObject.forEach { (key, value) ->
                out[key] = (value as? JsonPrimitive)?.longOrNull ?: 0L
            }
        }
        return out
    }

    private fun writeIndex(index: Map<String, Long>) {
        runCatching {
            Path(dir(), INDEX).writeAtomic(JsonObject(index.mapValues { JsonPrimitive(it.value) }).toString())
        }
    }
}
