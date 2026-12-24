package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.random.Random

/**
 * The configured model's mapping suggestion: the prompt (the header and a
 * few rows, digits scrambled unless the user sends real rows) and the reply
 * read into a profile. The user still confirms on the preview.
 */
object MappingSuggest {

    /** Data rows sent with the header. */
    const val SAMPLE_ROWS = 5

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val SYSTEM: String = """
        You map CSV exports of banks, brokers and crypto exchanges for a portfolio app.
        Answer with ONE JSON object and nothing else:
        {"delimiter": ";", "decimal": "," | "." | "auto", "dateFormat": "%d.%m.%Y" (strptime: %d %m %Y %y %H %M %S) or "auto",
         "headerRows": <lines above the header>, "columns": {<field>: <exact header name>},
         "kinds": {<exact value of the kind column>: <KIND>}, "defaultKind": <KIND>,
         "sign": "asis" (amounts carry the direction) | "negate" | "bykind" (amounts are magnitudes),
         "currency": "EUR", "target": "crypto" | "securities" | "card" | "bank" | "cash", "bookCash": true | false}
        Fields: ${MappingProfile.FIELDS.joinToString(", ")}. "date" is required; "amount" is the cash amount,
        "quantity" the units of the asset, "asset" a coin symbol, "isin" a security id.
        KIND is one of: ${RowKind.entries.joinToString(", ") { it.token }}.
        Target "securities" for ISIN wallets, "crypto" for coin wallets, "card" for card payments,
        "bank" for a bank account statement, "cash" for any other money account. bookCash = whether rows move a cash balance.
    """.trimIndent()

    private const val SCRAMBLED_NOTE =
        "Every digit below was replaced by a random one: a date or an amount can look impossible. " +
            "Where the order of day and month is not evident from the header, answer \"auto\" for dateFormat.\n"

    /** Every digit replaced by a random one: formats, separators and words survive, figures and ids do not. */
    fun scramble(text: String, random: Random = Random.Default): String =
        buildString(text.length) {
            for (c in text) append(if (c in '0'..'9') ('0' + random.nextInt(10)) else c)
        }

    /** The header block (up to the header line) and [SAMPLE_ROWS] data rows after it. */
    fun sample(lines: List<String>, headerRows: Int): List<String> {
        val header = headerRows.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
        return lines.take(header + 1) + lines.drop(header + 1).filter { it.isNotBlank() }.take(SAMPLE_ROWS)
    }

    fun userPrompt(lines: List<String>, headerRows: Int, scrambled: Boolean, random: Random = Random.Default): String {
        val rows = sample(lines, headerRows).joinToString("\n")
        return (if (scrambled) SCRAMBLED_NOTE else "") + "The file starts with these lines:\n" + if (scrambled) scramble(rows, random) else rows
    }

    /**
     * Reads the reply onto [base] (id and name stay): unknown kinds and
     * columns the header does not have are dropped. [lines] = the file. null = no JSON object.
     */
    fun parseReply(text: String, base: MappingProfile, lines: List<String>): MappingProfile? {
        val cleaned = LlmSummary.stripThinking(text)
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val root = runCatching { json.parseToJsonElement(cleaned.substring(start, end + 1)).jsonObject }
            .getOrNull() ?: return null
        fun str(key: String) = (root[key] as? JsonPrimitive)?.contentOrNull
        val format = base.copy(
            delimiter = str("delimiter")?.let { if (it == "\\t") '\t' else it.singleOrNull() } ?: base.delimiter,
            headerRows = (root["headerRows"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 20) ?: base.headerRows,
        )
        fun columnsIn(profile: MappingProfile): Map<String, String> {
            val byLower = MappingGuess.headerCells(lines, profile).associateBy { it.lowercase() }
            return (root["columns"] as? JsonObject)?.mapNotNull { (field, v) ->
                val name = (v as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val cell = byLower[name.lowercase()] ?: return@mapNotNull null
                if (field in MappingProfile.FIELDS) field to cell else null
            }?.toMap().orEmpty()
        }
        // The names belong to the reply's own header line, which may correct the
        // present one; where they are only on the present one, that one is right.
        val read = listOf(format, base).firstOrNull { "date" in columnsIn(it) }
        val kinds = (root["kinds"] as? JsonObject)?.mapNotNull { (word, v) ->
            RowKind.of((v as? JsonPrimitive)?.contentOrNull.orEmpty())?.takeIf { word.isNotBlank() }?.let { word to it }
        }.orEmpty().toMap()
        return base.copy(
            delimiter = (read ?: format).delimiter,
            headerRows = (read ?: format).headerRows,
            decimal = when (str("decimal")) {
                "," -> ','
                "." -> '.'
                "auto" -> null
                else -> base.decimal
            },
            dateFormat = str("dateFormat")?.takeIf { it == "auto" || '%' in it } ?: base.dateFormat,
            columns = read?.let { columnsIn(it) } ?: base.columns,
            // The model saw SAMPLE_ROWS rows, the guess the whole file.
            kinds = (base.kinds.toMap() + kinds).toList(),
            defaultKind = str("defaultKind")?.let { RowKind.of(it) } ?: base.defaultKind,
            sign = str("sign")?.let { SignMode.of(it) } ?: base.sign,
            currency = str("currency")?.uppercase()?.takeIf { it.length in 3..10 } ?: base.currency,
            target = str("target")?.let { MappingTarget.of(it) } ?: base.target,
            bookCash = (root["bookCash"] as? JsonPrimitive)?.booleanOrNull ?: base.bookCash,
        )
    }

    /** The host the request goes to (shown on the consent sheet). */
    fun hostOf(endpoint: LlmSummary.Endpoint): String? =
        LlmSummary.request(endpoint, "", "").getOrNull()?.let { LlmSummary.hostOf(it.url) }
}
