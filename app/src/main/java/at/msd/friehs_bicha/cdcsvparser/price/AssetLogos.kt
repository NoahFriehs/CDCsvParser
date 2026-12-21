package at.msd.friehs_bicha.cdcsvparser.price

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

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

    private val memory = LruCache<String, ImageBitmap>(64)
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

    private fun dir(context: Context) = File(context.filesDir, DIR)

    private fun fileOf(context: Context, symbol: String) = File(dir(context), "$symbol.png")

    /**
     * The cached logo of [symbol]; null = none (the monogram). A symbol with
     * no live price by design is a namesake: a logo cached before it was
     * judged one shows another coin's brand. Reads the disk: call off the
     * main thread.
     */
    fun cached(context: Context, symbol: String): ImageBitmap? {
        if (CryptoPricesCryptoCompare.noLivePrice(symbol)) return null
        memory.get(symbol)?.let { return it }
        synchronized(missesLock) { if (symbol in misses) return null }
        val file = fileOf(context, symbol)
        val bitmap = if (file.isFile) runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() else null
        if (bitmap == null) {
            synchronized(missesLock) { misses.add(symbol) }
            return null
        }
        return bitmap.asImageBitmap().also { memory.put(symbol, it) }
    }

    /** Fetches the missing / stale logos of [symbols]: at most one markets call per pass. */
    suspend fun refresh(context: Context, symbols: Collection<String>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = readIndex(context)
            val (namesakes, coins) = symbols.partition { CryptoPricesCryptoCompare.noLivePrice(it) }
            // Drop a namesake's stale file; it is fetched again if the ruling expires.
            val purged = namesakes.filter { it in index || fileOf(context, it).isFile }
            purged.forEach {
                index.remove(it)
                fileOf(context, it).delete()
                memory.remove(it)
            }
            if (purged.isNotEmpty()) {
                writeIndex(context, index)
                FileLog.d(TAG, "${purged.size} namesake logo(s) dropped")
            }
            val wanted = due(coins, index, System.currentTimeMillis())
            if (wanted.isEmpty()) return@withLock
            val provider = AssetValue.getInstance().priceProvider as? CryptoPricesCryptoCompare ?: return@withLock
            val urls = provider.fetchLogoUrls(wanted) ?: return@withLock
            var landed = 0
            for ((symbol, url) in urls) {
                val bitmap = download(url) ?: continue
                dir(context).mkdirs()
                runCatching {
                    fileOf(context, symbol).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }.onSuccess {
                    index[symbol] = System.currentTimeMillis()
                    memory.remove(symbol)
                    synchronized(missesLock) { misses.remove(symbol) }
                    landed++
                }
            }
            if (landed > 0) {
                writeIndex(context, index)
                versionState.value++
                FileLog.d(TAG, "$landed logo(s) cached")
            }
        }
    }

    /** Removes every cached logo (delete all data, delete price caches). */
    fun wipe(context: Context) {
        dir(context).deleteRecursively()
        memory.evictAll()
        synchronized(missesLock) { misses.clear() }
        versionState.value++
    }

    private fun download(url: String): Bitmap? = runCatching {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = false
        try {
            if (connection.responseCode != 200) return@runCatching null
            val raw = connection.inputStream.use { BitmapFactory.decodeStream(it) } ?: return@runCatching null
            raw.scale(SIZE_PX, SIZE_PX)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun readIndex(context: Context): MutableMap<String, Long> {
        val file = File(dir(context), INDEX)
        val out = HashMap<String, Long>()
        if (!file.isFile) return out
        runCatching {
            val json = JSONObject(file.readText())
            for (key in json.keys()) out[key] = json.optLong(key)
        }
        return out
    }

    private fun writeIndex(context: Context, index: Map<String, Long>) {
        runCatching {
            val json = JSONObject()
            index.forEach { (k, v) -> json.put(k, v) }
            File(dir(context), INDEX).writeAtomic(json.toString())
        }
    }
}
