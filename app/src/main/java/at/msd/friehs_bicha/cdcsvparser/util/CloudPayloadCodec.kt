package at.msd.friehs_bicha.cdcsvparser.util

import com.google.firebase.Timestamp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The cloud document payload codec (pure): the firestore-shaped map of the
 * [CoreCipher.PAYLOAD_COLLECTIONS] (+ the optional [OWN_EXPORT] text) <->
 * UTF-8 JSON bytes, the plaintext that [CoreCipher] encrypts.
 */
object CloudPayloadCodec {

    /**
     * The app's own CSV export (every row field + the balance sheet): a
     * restore that finds it rebuilds the full model from it. Older
     * versions read the collections and skip it.
     */
    const val OWN_EXPORT = "ownExport"

    /** A Firestore document holds at most 1 MiB; the encrypted payload stays below this. */
    const val LIMIT_BYTES = 900_000

    /** What a compressed payload may unpack to: a damaged document must not fill the memory. */
    private const val UNPACKED_LIMIT_BYTES = 32_000_000

    /** The payload does not fit one document, not even compressed. */
    class PayloadTooLargeException(message: String) : Exception(message)

    /** The payload bytes are not a well-formed payload document. */
    class PayloadCodecException(message: String, cause: Throwable? = null) :
        Exception(message, cause)


    /**
     * Serializes the firestore-shaped payload map (the five collections
     * of primitive-typed entry maps - exactly what the Firestore readers
     * consume after a round trip) into UTF-8 JSON bytes. Dates ride as
     * millisecond numbers (the values the app writes always have
     * millisecond precision).
     */
    fun encodePayload(payload: Map<String, Any?>): ByteArray {
        for (collection in CoreCipher.PAYLOAD_COLLECTIONS) {
            if (payload[collection] !is List<*>) {
                throw PayloadCodecException("payload collection missing or wrong type: $collection")
            }
        }
        val root = buildJsonObject {
            for (collection in CoreCipher.PAYLOAD_COLLECTIONS) {
                put(
                    collection,
                    JsonArray((payload[collection] as List<*>).map { elementOf(it) }),
                )
            }
            (payload[OWN_EXPORT] as? String)?.let { put(OWN_EXPORT, it) }
        }
        return root.toString().toByteArray(Charsets.UTF_8)
    }

    /** [plain] compressed; the export text shrinks to about a quarter. */
    fun compress(plain: ByteArray): ByteArray {
        if (plain.size > UNPACKED_LIMIT_BYTES) throw PayloadTooLargeException("payload of ${plain.size} bytes")
        return ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(plain) } }.toByteArray()
    }

    /** Reverses [compress]. */
    fun decompress(packed: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(packed.size * 4)
        try {
            GZIPInputStream(packed.inputStream()).use { input ->
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    if (out.size() + read > UNPACKED_LIMIT_BYTES) throw PayloadCodecException("payload unpacks to too much")
                    out.write(chunk, 0, read)
                }
            }
        } catch (e: IOException) {
            throw PayloadCodecException("payload is not compressed data", e)
        }
        return out.toByteArray()
    }

    /** Reverses [encodePayload] into the firestore-shaped map (Java collections). */
    fun decodePayload(bytes: ByteArray): HashMap<String, Any> {
        val root = try {
            Json.parseToJsonElement(bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw PayloadCodecException("payload is not well-formed JSON", e)
        }
        val rootObject = root as? JsonObject
            ?: throw PayloadCodecException("payload root is not an object")
        val out = HashMap<String, Any>()
        for (collection in CoreCipher.PAYLOAD_COLLECTIONS) {
            val array = rootObject[collection] as? JsonArray
                ?: throw PayloadCodecException("payload collection missing: $collection")
            val list = java.util.ArrayList<HashMap<String, *>>()
            for (element in array) {
                list.add(objectToMap(element))
            }
            out[collection] = list
        }
        ((rootObject[OWN_EXPORT] as? JsonPrimitive)?.takeIf { it.isString })?.let { out[OWN_EXPORT] = it.content }
        return out
    }

    private fun elementOf(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is String -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Byte, is Short, is Int, is Long -> JsonPrimitive((value as Number).toLong())
        is Float -> JsonPrimitive(value.toDouble())
        is Double -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value.toLong())
        is Timestamp -> JsonPrimitive(value.toDate().time)
        is java.util.Date -> JsonPrimitive(value.time)
        is Map<*, *> -> buildJsonObject {
            for ((key, entry) in value) put(key.toString(), elementOf(entry))
        }

        is List<*> -> JsonArray(value.map { elementOf(it) })
        else -> throw PayloadCodecException(
            "unsupported payload value type: ${value.javaClass.name}"
        )
    }

    private fun objectToMap(element: JsonElement): HashMap<String, Any?> {
        val obj = element as? JsonObject
            ?: throw PayloadCodecException("payload entry is not an object")
        val out = HashMap<String, Any?>()
        for ((key, entry) in obj) {
            out[key] = valueOf(entry)
        }
        // Transaction entries (top-level AND nested inside wallets) carry
        // `date` as milliseconds; the restore readers expect the Firestore
        // date object there. Wallet entries carry no `date` key, so the key
        // test alone is sufficient.
        (out["date"] as? Number)?.let { millis -> out["date"] = dateFromMillis(millis) }
        return out
    }

    private fun valueOf(element: JsonElement): Any? = when {
        element is JsonNull -> null
        element is JsonObject -> objectToMap(element)
        element is JsonArray -> {
            val list = java.util.ArrayList<Any?>()
            element.forEach { list.add(valueOf(it)) }
            list
        }

        element is JsonPrimitive -> when {
            element.isString -> element.content
            element.booleanOrNull != null -> element.boolean
            element.content.toIntOrNull() != null -> element.content.toInt()
            element.content.toLongOrNull() != null -> element.content.toLong()
            element.content.toDoubleOrNull() != null -> element.content.toDouble()
            else -> throw PayloadCodecException(
                "unsupported JSON primitive: ${element.content}"
            )
        }

        // JsonLiteral subclasses that are not JsonPrimitive (the sealed
        // JsonElement hierarchy leaves no other branch, but the check must
        // be total).
        else -> throw PayloadCodecException("unsupported JSON element: $element")
    }

    /** The Firestore date object for milliseconds since the epoch. */
    private fun dateFromMillis(millis: Number): Timestamp {
        val ms = millis.toLong()
        var seconds = ms / 1000
        var nanos = ((ms % 1000) * 1_000_000).toInt()
        if (nanos < 0) {
            nanos += 1_000_000_000
            seconds -= 1
        }
        return Timestamp(seconds, nanos)
    }
}
