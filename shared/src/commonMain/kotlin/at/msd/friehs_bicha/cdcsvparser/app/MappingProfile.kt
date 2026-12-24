package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey

/** The row kinds a mapping profile turns the file's kind words into (the core's tokens). */
enum class RowKind(val token: String) {
    BUY("BUY"), SELL("SELL"), DEPOSIT("DEPOSIT"), WITHDRAWAL("WITHDRAWAL"), DIVIDEND("DIVIDEND"),
    INTEREST("INTEREST"), FEE("FEE"), TAX("TAX"), CARD("CARD"), REWARD("REWARD"),
    TRANSFER_IN("TRANSFER_IN"), TRANSFER_OUT("TRANSFER_OUT"), IGNORE("IGNORE");

    companion object {
        fun of(token: String): RowKind? = entries.firstOrNull { it.token == token }
    }
}

/** Where the file's amounts carry the cash direction (see the core's MappedCsv::Sign). */
enum class SignMode(val token: String) {
    AS_IS("asis"), NEGATE("negate"), BY_KIND("bykind");

    companion object {
        fun of(token: String): SignMode? = entries.firstOrNull { it.token == token }
    }
}

/** Where an asset row books: a coin wallet, a wallet per ISIN, or none (card / cash files). */
enum class MappingTarget(val token: String) {
    CRYPTO("crypto"), SECURITIES("securities"), CARD("card"), CASH("cash"), BANK("bank");

    companion object {
        fun of(token: String): MappingTarget? = entries.firstOrNull { it.token == token }
    }
}

/**
 * A mapping profile: how the core reads a CSV it has no parser for. The
 * line form (`MP;<id>;<name>;<k=v|...>`) is the core's sheet line; the core
 * validates and normalizes it, this side only builds and reads it.
 */
data class MappingProfile(
    val id: String,
    val name: String,
    val delimiter: Char = ',',
    /** '.' or ','; null = auto. */
    val decimal: Char? = null,
    val dateFormat: String = "auto",
    val headerRows: Int = 0,
    val signature: String = "",
    val matchByColumns: Boolean = false,
    /** field -> the header name of its column */
    val columns: Map<String, String> = emptyMap(),
    /** file kind word -> kind */
    val kinds: List<Pair<String, RowKind>> = emptyList(),
    val defaultKind: RowKind = RowKind.IGNORE,
    val sign: SignMode = SignMode.AS_IS,
    val currency: String = "EUR",
    val target: MappingTarget = MappingTarget.SECURITIES,
    val bookCash: Boolean = true,
    val verified: Boolean = true,
    /** An Austrian bank or broker: it withholds the KESt (the E1kv's "mit KESt-Abzug" column). */
    val domestic: Boolean = false,
    val extra: Map<String, String> = emptyMap(),
) {
    /** The core takes the profile's typed fields (it refuses a date format without a field and an empty currency). */
    val savable: Boolean get() = "date" in columns && name.isNotBlank() && dateFormatOk && currencyOk
    val dateFormatOk: Boolean get() = dateFormat == "auto" || '%' in dateFormat
    val currencyOk: Boolean get() = currency.isNotBlank()

    /** Only the target: a card file books no cash whatever [bookCash] says, and the choice stands for the next target. */
    fun withTarget(next: MappingTarget): MappingProfile = copy(target = next)

    fun toLine(): String {
        val kv = buildList {
            add("d" to delimiter.toString())
            add("dc" to (decimal?.toString() ?: "auto"))
            add("df" to dateFormat)
            add("hr" to headerRows.toString())
            if (signature.isNotEmpty()) add("sig" to signature)
            if (matchByColumns) add("mc" to "1")
            columns.sortedByKey().forEach { (field, name) -> add("c.$field" to name) }
            kinds.forEach { (word, kind) -> add("k.$word" to kind.token) }
            add("kd" to defaultKind.token)
            add("sg" to sign.token)
            add("cu" to currency)
            add("t" to target.token)
            add("cl" to if (bookCash) "1" else "0")
            if (!verified) add("v" to "0")
            if (domestic) add("dm" to "1")
            extra.forEach { (k, v) -> add(k to v) }
        }
        return "MP;$id;${encode(name)};" + kv.joinToString("|") { (k, v) -> encode(k) + "=" + encode(v) }
    }

    companion object {
        /** The core's limit for a profile's name, in UTF-8 bytes. */
        private const val MAX_NAME_BYTES = 64

        /** [name] cut to what the core takes ("ü" counts twice). */
        fun clippedName(name: String): String {
            var out = name.take(MAX_NAME_BYTES)
            while (out.encodeToByteArray().size > MAX_NAME_BYTES) out = out.dropLast(1)
            return out
        }

        /** The fields a profile can map, in the order the editor shows them. */
        val FIELDS = listOf(
            "date", "amount", "kind", "asset", "isin", "name", "quantity", "price", "fee", "tax",
            "currency", "description", "id", "iban", "mandate", "creditor", "account",
        )

        private val ID = Regex("[A-Za-z0-9-]{1,64}")

        /** [draft] = still being edited: the date column may be missing. */
        fun fromLine(line: String, draft: Boolean = false): MappingProfile? {
            val parts = line.split(';', limit = 4)
            if (parts.size != 4 || parts[0] != "MP" || !ID.matches(parts[1])) return null
            val name = decode(parts[2])
            if (name.isEmpty()) return null
            var p = MappingProfile(id = parts[1], name = name)
            val columns = mutableMapOf<String, String>()
            val kinds = mutableListOf<Pair<String, RowKind>>()
            val extra = mutableMapOf<String, String>()
            for (pair in parts[3].split('|')) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq < 0) return null
                val key = decode(pair.substring(0, eq))
                val value = decode(pair.substring(eq + 1))
                p = when {
                    key == "d" -> p.copy(delimiter = value.singleOrNull() ?: return null)
                    key == "dc" -> p.copy(decimal = if (value == "auto") null else value.singleOrNull() ?: return null)
                    key == "df" -> p.copy(dateFormat = value)
                    key == "hr" -> p.copy(headerRows = value.toIntOrNull() ?: return null)
                    key == "sig" -> p.copy(signature = value)
                    key == "mc" -> p.copy(matchByColumns = value == "1")
                    key.startsWith("c.") -> p.also {
                        if (key.substring(2) in FIELDS) columns[key.substring(2)] = value else extra[key] = value
                    }
                    key.startsWith("k.") -> p.also { kinds.add(key.substring(2) to (RowKind.of(value) ?: return null)) }
                    key == "kd" -> p.copy(defaultKind = RowKind.of(value) ?: return null)
                    key == "sg" -> p.copy(sign = SignMode.of(value) ?: return null)
                    key == "cu" -> p.copy(currency = value)
                    key == "t" -> p.copy(target = MappingTarget.of(value) ?: return null)
                    key == "cl" -> p.copy(bookCash = value != "0")
                    key == "v" -> p.copy(verified = value != "0")
                    key == "dm" -> p.copy(domestic = value == "1")
                    else -> p.also { extra[key] = value }
                }
            }
            if (!draft && "date" !in columns) return null
            return p.copy(columns = columns, kinds = kinds, extra = extra)
        }

        private val ENCODED = setOf(';', '|', '=', '%', '\n', '\r', '\t')

        fun encode(s: String): String = buildString {
            for (c in s) {
                if (c in ENCODED) append('%').append(c.code.toString(16).uppercase().padStart(2, '0'))
                else append(c)
            }
        }

        fun decode(s: String): String {
            val bytes = ArrayList<Byte>()
            var i = 0
            val raw = s.encodeToByteArray()
            while (i < raw.size) {
                val b = raw[i]
                if (b == '%'.code.toByte() && i + 2 < raw.size) {
                    val hex = raw.decodeToString(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        bytes.add(hex.toByte())
                        i += 3
                        continue
                    }
                }
                bytes.add(b)
                i++
            }
            return bytes.toByteArray().decodeToString()
        }
    }
}
