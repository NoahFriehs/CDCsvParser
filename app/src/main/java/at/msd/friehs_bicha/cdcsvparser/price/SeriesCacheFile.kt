package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * The on-disk shape both price-history caches share:
 * `{"SYMBOL": {"<stampKey>": <epoch day>, "p": [[<ts>, <price>], ...]}}`.
 * kotlinx.serialization rather than org.json, so the caches also work in
 * JVM tests (android.jar's org.json is a stub there).
 */
internal object SeriesCacheFile {

    /** One symbol's entry: the stamp day and its (ts, price) points. */
    data class Entry(val stamp: Long, val points: List<Pair<Long, Double>>)

    /**
     * Reads [file]; entries without a valid [stampKey] or point list are
     * skipped, malformed points dropped. A missing file reads as empty;
     * an unparsable one throws (the caller logs and refetches).
     */
    fun read(file: File, stampKey: String): Map<String, Entry> {
        if (!file.exists()) return emptyMap()
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        val out = LinkedHashMap<String, Entry>()
        for ((symbol, value) in root) {
            val obj = value as? JsonObject ?: continue
            val stamp = (obj[stampKey] as? JsonPrimitive)?.longOrNull ?: continue
            if (stamp < 0) continue
            val arr = obj["p"] as? JsonArray ?: continue
            val points = ArrayList<Pair<Long, Double>>(arr.size)
            for (pt in arr) {
                val pair = pt as? JsonArray ?: continue
                if (pair.size != 2) continue
                val ts = pair[0].jsonPrimitive.longOrNull ?: continue
                val price = pair[1].jsonPrimitive.doubleOrNull ?: continue
                points.add(ts to price)
            }
            out[symbol] = Entry(stamp, points)
        }
        return out
    }

    /**
     * Writes [entries] to [file] through a temp file + rename. A superseded
     * history pass can still be saving while its successor writes, so each
     * write gets its own temp file and the renames are serialized: two
     * writers sharing one temp name interleave into an unreadable cache.
     */
    fun write(file: File, stampKey: String, entries: Map<String, Entry>) {
        val root = JsonObject(
            entries.mapValues { (_, entry) ->
                JsonObject(
                    mapOf(
                        stampKey to JsonPrimitive(entry.stamp),
                        "p" to JsonArray(
                            entry.points.map { (ts, price) -> JsonArray(listOf(JsonPrimitive(ts), JsonPrimitive(price))) },
                        ),
                    ),
                )
            },
        )
        val tmp = File.createTempFile(file.name, ".tmp", file.parentFile)
        try {
            tmp.writeText(root.toString())
            synchronized(writeLock) {
                if (!tmp.renameTo(file)) tmp.copyTo(file, overwrite = true)
            }
        } finally {
            tmp.delete()
        }
    }

    private val writeLock = Any()
}
