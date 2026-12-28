package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.ui.platform.buildName
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.PasswordCipher
import kotlinx.io.Buffer
import kotlinx.io.EOFException
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.TimeSource

/**
 * The file of a full copy: a readable header (versions, time, how the key is
 * made) and the content, compressed and encrypted under the user's password.
 * Pure: no file is read or written here.
 */
@OptIn(ExperimentalEncodingApi::class)
object FullCopyFile {
    const val FORMAT = 1

    /** The core's save version this build writes; it reads every older one (pinned to the core by a test). */
    const val SAVE_VERSION = 10

    const val EXTENSION = ".cdcsvcopy"

    private const val MAGIC = "CDCSVCOPY"
    private const val SALT_BYTES = 16
    private const val ITERATIONS = 600_000

    /** The count is a running time, and whoever writes the file picks it. */
    private const val MAX_ITERATIONS = 10_000_000
    private const val MAX_HEADER = 4_096
    private const val MAX_CONTENT = 400 * 1024 * 1024
    private const val MAX_FILES = 10_000

    class Entry(val name: String, val modifiedMs: Long, val bytes: ByteArray)

    /** [modes] = the core's row modes, compared after the load; [settings] by key. */
    class Content(val modes: Int, val settings: JsonObject, val files: List<Entry>)

    /** What the header tells before any password is asked for. */
    class Header(val createdMs: Long, internal val salt: ByteArray, internal val iterations: Int, val build: String, internal val raw: ByteArray, internal val sealed: ByteArray)

    sealed interface Look {
        class Ok(val header: Header) : Look

        /** Written by a newer app: this one would take its save for a damaged one. */
        data object TooNew : Look
        data object NoCopy : Look
    }

    fun write(content: Content, password: String, createdMs: Long, cipher: PasswordCipher, iterations: Int = ITERATIONS): ByteArray {
        val salt = cipher.randomBytes(SALT_BYTES)
        val header = buildJsonObject {
            put("format", FORMAT)
            put("save", SAVE_VERSION)
            put("created", createdMs)
            put("build", buildName)
            put("salt", Base64.encode(salt))
            put("iterations", iterations)
        }.toString().encodeToByteArray()
        val sealed = cipher.seal(cipher.compress(encode(content)), password, salt, iterations, header)
        return Buffer().apply {
            writeString(MAGIC)
            writeInt(header.size)
            write(header)
            write(sealed)
        }.readByteArray()
    }

    fun isCopy(bytes: ByteArray): Boolean = bytes.size > MAGIC.length && bytes.decodeToString(0, MAGIC.length) == MAGIC

    fun look(bytes: ByteArray): Look {
        if (!isCopy(bytes)) return Look.NoCopy
        return try {
            val source = Buffer().apply { write(bytes, MAGIC.length) }
            val size = source.readInt()
            if (size !in 1..MAX_HEADER) return Look.NoCopy
            val raw = source.readByteArray(size)
            val json = Json.parseToJsonElement(raw.decodeToString()) as? JsonObject ?: return Look.NoCopy
            fun number(key: String) = json[key]?.jsonPrimitive?.intOrNull
            val format = number("format") ?: return Look.NoCopy
            val save = number("save") ?: return Look.NoCopy
            if (format > FORMAT || save > SAVE_VERSION) return Look.TooNew
            val iterations = number("iterations")?.takeIf { it in 1..MAX_ITERATIONS } ?: return Look.NoCopy
            val salt = Base64.decode(json["salt"]?.jsonPrimitive?.content ?: return Look.NoCopy)
            if (salt.isEmpty()) return Look.NoCopy
            Look.Ok(Header(json["created"]?.jsonPrimitive?.longOrNull ?: 0L, salt, iterations, build = json["build"]?.jsonPrimitive?.content.orEmpty(), raw = raw, sealed = source.readByteArray()))
        } catch (_: EOFException) {
            Look.NoCopy
        } catch (_: IllegalArgumentException) {
            Look.NoCopy
        }
    }

    /** null = another password, or the file was changed. */
    fun open(header: Header, password: String, cipher: PasswordCipher): Content? {
        val start = TimeSource.Monotonic.markNow()
        val packed = cipher.open(header.sealed, password, header.salt, header.iterations, header.raw)
        FileLog.d("FullCopy", "Key and decryption took ${start.elapsedNow().inWholeMilliseconds} ms.")
        return packed?.let { cipher.decompress(it, MAX_CONTENT) }?.let(::decode)
    }

    private fun encode(content: Content): ByteArray = Buffer().apply {
        writeInt(content.modes)
        block(content.settings.toString().encodeToByteArray())
        writeInt(content.files.size)
        content.files.forEach {
            block(it.name.encodeToByteArray())
            writeLong(it.modifiedMs)
            block(it.bytes)
        }
    }.readByteArray()

    private fun decode(bytes: ByteArray): Content? = try {
        val source = Buffer().apply { write(bytes) }
        val modes = source.readInt()
        val settings = Json.parseToJsonElement(source.block().decodeToString()) as JsonObject
        val count = source.readInt()
        require(count in 0..MAX_FILES)
        Content(modes, settings, List(count) { Entry(source.block().decodeToString(), source.readLong(), source.block()) })
    } catch (_: EOFException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: ClassCastException) {
        null
    }

    private fun Buffer.block(bytes: ByteArray) {
        writeInt(bytes.size)
        write(bytes)
    }

    private fun Buffer.block(): ByteArray {
        val length = readInt()
        require(length >= 0 && length <= size)
        return readByteArray(length)
    }
}
