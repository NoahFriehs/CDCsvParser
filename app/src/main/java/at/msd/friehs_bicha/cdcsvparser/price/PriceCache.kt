package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.Serializable
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Object to store prices for 5 mins
 *
 * Backed by a ConcurrentHashMap: the cache is written from the background
 * price-check thread and read from the core/UI threads.
 */
class PriceCache : Serializable {
    private val cache: ConcurrentHashMap<String, Cache> = ConcurrentHashMap()

    /**
     * Bumped whenever a cached price VALUE changes (or the cache is
     * cleared). Consumers that priced something from this cache compare
     * it against the generation they used, to tell "the figures I show
     * are outdated" apart from "the cache was merely refreshed with the
     * same values".
     */
    private val generation = AtomicLong()

    fun generation(): Long = generation.get()

    /**
     * Checks if the price of the symbol is stored
     *
     * @param symbol the symbol to be checked for
     * @return a price if it has it it else -1
     */
    fun checkCache(symbol: String): Double {
        val cacheToCheck = cache[symbol]
        if (cacheToCheck != null)
        {
            if (cacheToCheck.isOlderThanFiveMinutes) {
                FileLog.d("PriceCache", "removed cache for ${cacheToCheck.id}")
                if (cache.remove(symbol) != null) generation.incrementAndGet()
                return -1.0
            }
            return cacheToCheck.price
        }
        return -1.0
    }

    fun testCache(symbol: String): Boolean {
        // One read: checkCache may remove the entry between two lookups.
        return cache[symbol]?.let { !it.isOlderThanFiveMinutes } ?: false
    }

    /** Drops every entry (the Settings "delete cache" feature). */
    fun clear() {
        cache.clear()
        generation.incrementAndGet()
    }

    /**
     * Adds a price to the cache
     *
     * @param symbol the symbol of the price
     * @param price the price to be added
     */
    fun addPrice(symbol: String, price: Double) {
        addPrice(symbol, price, Instant.now())
    }

    /** Test seam: adds an entry with an explicit creation time (aging). */
    internal fun addPrice(symbol: String, price: Double, creationTime: Instant) {
        val cacheToAdd = Cache(symbol, price, creationTime)
        val previous = cache.put(symbol, cacheToAdd)
        if (previous == null || previous.price != price) generation.incrementAndGet()
        FileLog.d("PriceCache", "added cache for ${cacheToAdd.id}")
    }

    /**
     * Returns the last stored price even if it is past the 5-minute TTL.
     * UI rows fall back to it instead of showing 0.0 while a background
     * refresh is running.
     *
     * @return the stale price, or null if the symbol was never cached
     */
    fun getStale(symbol: String): Double? = cache[symbol]?.price

    /**
     * Creation times of the entries for [symbols] that have a cache
     * entry (fresh or stale); symbols without an entry simply don't
     * appear. Feeds the offline note's "oldest cached price" age.
     */
    fun creationTimesFor(symbols: Collection<String>): List<Instant> =
        symbols.mapNotNull { cache[it]?.creationTime }

    /**
     * @return true if no cache entry is within the TTL anymore (empty cache
     * or everything older than five minutes)
     */
    fun isStale(): Boolean = cache.values.none { !it.isOlderThanFiveMinutes }

    /**
     * Returns a snapshot of the cached symbols.
     *
     * @return all symbols that currently have a cache entry (may be stale)
     */
    fun keys(): List<String> = cache.keys.toList()

    /**
     * The entries as JSON (`{"BTC":[price, epochMillis], …}`) - the creation
     * time travels along, so a restored price stays as old as it was.
     */
    fun toJson(): String = buildJsonObject {
        cache.forEach { (symbol, c) ->
            put(symbol, buildJsonArray {
                add(c.price)
                add(c.creationTime.toEpochMilli())
            })
        }
    }.toString()

    /**
     * Restores entries from [toJson] output without replacing newer ones
     * already in memory; malformed entries are skipped.
     *
     * @return how many entries were restored
     */
    fun restoreJson(text: String): Int {
        val json = Json.parseToJsonElement(text).jsonObject
        var restored = 0
        for ((symbol, value) in json) {
            val entry = value as? JsonArray ?: continue
            val price = (entry.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: continue
            val time = (entry.getOrNull(1) as? JsonPrimitive)?.longOrNull ?: continue
            if (!price.isFinite() || price < 0.0 || time < 0L) continue
            val created = Instant.ofEpochMilli(time)
            val previous = cache[symbol]
            if (previous != null && !previous.creationTime.isBefore(created)) continue
            cache[symbol] = Cache(symbol, price, created)
            restored++
        }
        if (restored > 0) generation.incrementAndGet()
        return restored
    }

    fun reloadCache(assetValue: AssetValue) {
        cache.forEach {
            val price = assetValue.getPrice(it.key)
            if (price != 0.0) {
                cache[it.key] = Cache(it.key, price)
            }
        }
    }


}


/**
 * Cache class to store a symbol with the price and the time of creation
 */
class Cache(
    val id: String?,
    val price: Double,
    val creationTime: Instant = Instant.now(),
) : Serializable {

    /**
     * Checks if the object is older than five minutes
     *
     * @return true if it is older than five minutes
     */
    val isOlderThanFiveMinutes: Boolean
        get() = Instant.now().isAfter(creationTime.plusSeconds(300))
}