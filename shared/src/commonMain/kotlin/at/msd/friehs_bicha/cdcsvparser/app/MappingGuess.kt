package at.msd.friehs_bicha.cdcsvparser.app

/**
 * The first draft of a profile for an unknown CSV: delimiter, header row,
 * the columns by their header names (English and German), the kind words
 * by keyword. The user corrects it on the preview; nothing here books.
 */
object MappingGuess {

    private val DELIMITERS = listOf(';', ',', '\t', '|')

    /** Header-name keywords per field, most specific first. */
    private val COLUMN_WORDS: List<Pair<String, List<String>>> = listOf(
        "isin" to listOf("isin"),
        // Before "iban": a statement names the own account and the partner's.
        "account" to listOf("eigene iban", "own iban", "own account", "account iban"),
        "iban" to listOf("iban"),
        "mandate" to listOf("mandats id", "mandatsreferenz", "mandate reference", "mandate id", "mandate"),
        "creditor" to listOf("creditor id", "gläubiger-id", "gläubiger id", "glaeubiger id", "creditor"),
        "date" to listOf("date", "datum", "buchtag", "buchungsdatum", "buchungstag", "timestamp", "time", "zeit"),
        "quantity" to listOf("quantity", "qty", "stück", "stueck", "anzahl", "nominal", "units", "shares", "menge", "volume"),
        "price" to listOf("price", "kurs", "preis", "rate"),
        "fee" to listOf("fee", "gebühr", "gebuehr", "provision", "commission", "spesen"),
        "tax" to listOf("tax", "steuer"),
        "kind" to listOf("type", "typ", "kind", "art", "buchungsinformationen", "transaktionsart", "operation"),
        "currency" to listOf("currency", "währung", "waehrung", "ccy"),
        "asset" to listOf("asset", "coin", "symbol", "ticker", "crypto"),
        "name" to listOf("name", "bezeichnung", "wertpapier", "security", "instrument"),
        "amount" to listOf("amount", "betrag", "total", "value", "wert", "umsatz", "summe"),
        "description" to listOf("description", "beschreibung", "verwendungszweck", "empfänger", "merchant", "text", "details"),
        "id" to listOf("txid", "transaction id", "id", "reference", "referenz", "order"),
    )

    private val KIND_WORDS: List<Pair<String, RowKind>> = listOf(
        // First: a tax or a fee names what it was taken on ("Kapitalertragsteuer", "Kaufgebühr").
        "steuer" to RowKind.TAX, "tax" to RowKind.TAX,
        "gebühr" to RowKind.FEE, "fee" to RowKind.FEE,
        "verkauf" to RowKind.SELL, "sell" to RowKind.SELL, "sale" to RowKind.SELL,
        "kauf" to RowKind.BUY, "buy" to RowKind.BUY, "purchase" to RowKind.BUY, "sparplan" to RowKind.BUY,
        "einzahlung" to RowKind.DEPOSIT, "deposit" to RowKind.DEPOSIT, "top up" to RowKind.DEPOSIT, "top-up" to RowKind.DEPOSIT,
        "auszahlung" to RowKind.WITHDRAWAL, "withdraw" to RowKind.WITHDRAWAL, "payout" to RowKind.WITHDRAWAL,
        "dividend" to RowKind.DIVIDEND, "ausschüttung" to RowKind.DIVIDEND, "ertrag" to RowKind.DIVIDEND,
        "interest" to RowKind.INTEREST, "zins" to RowKind.INTEREST,
        "karte" to RowKind.CARD, "card" to RowKind.CARD,
        "reward" to RowKind.REWARD, "staking" to RowKind.REWARD, "bonus" to RowKind.REWARD, "cashback" to RowKind.REWARD,
        "receive" to RowKind.TRANSFER_IN, "send" to RowKind.TRANSFER_OUT,
    )

    /** RFC-4180-style split: quotes open a field only at its start, "" is a quote. */
    fun split(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val s = line.removePrefix("\uFEFF").trimEnd('\r', '\n')
        while (i < s.length) {
            val c = s[i]
            when {
                quoted && c == '"' && i + 1 < s.length && s[i + 1] == '"' -> { cell.append('"'); i++ }
                quoted && c == '"' -> quoted = false
                !quoted && c == '"' && cell.isEmpty() -> quoted = true
                !quoted && c == delimiter -> { out += cell.toString(); cell.clear() }
                else -> cell.append(c)
            }
            i++
        }
        out += cell.toString()
        return out.map { it.trim() }
    }

    fun delimiterOf(lines: List<String>): Char {
        val sample = lines.take(10).filter { it.isNotBlank() }
        return DELIMITERS.maxByOrNull { d -> sample.sumOf { line -> split(line, d).size - 1 } } ?: ','
    }

    /**
     * The first of the leading lines that names a date and another column, else
     * the first with the most cells: a title block above it is skipped, and
     * rows with a cell more than their header do not pass for it.
     */
    fun headerRowOf(lines: List<String>, delimiter: Char): Int {
        val head = lines.take(15)
        val named = head.indexOfFirst { line -> columnsOf(split(line, delimiter).filter { it.isNotEmpty() }).let { "date" in it && it.size > 1 } }
        if (named >= 0) return named
        val widest = head.maxOfOrNull { split(it, delimiter).size } ?: return 0
        return head.indexOfFirst { split(it, delimiter).size == widest }.coerceAtLeast(0)
    }

    /**
     * [current] with the settings of [template] ("Start from"): the file
     * format, columns, kinds, target and sign; the id and the found header
     * stay, the name comes from the template.
     */
    fun startFrom(current: MappingProfile, template: MappingProfile): MappingProfile =
        template.copy(id = current.id, signature = current.signature)

    /**
     * The lines the editor shows for a saved profile without its file: the
     * skipped rows, then its header (the saved signature, else the mapped
     * column names), so every column it knows stays pickable.
     */
    fun linesOf(profile: MappingProfile): List<String> {
        val header = profile.signature.ifEmpty { profile.columns.values.distinct().joinToString(profile.delimiter.toString()) }
        return List(profile.headerRows) { "" } + header
    }

    fun headerCells(lines: List<String>, profile: MappingProfile): List<String> =
        lines.getOrNull(profile.headerRows)?.let { split(it, profile.delimiter) }.orEmpty().filter { it.isNotEmpty() }

    /** The distinct non-empty cells of the kind column (at most [limit]), in file order. */
    fun kindWords(lines: List<String>, profile: MappingProfile, limit: Int = 40): List<String> {
        val column = profile.columns["kind"] ?: return emptyList()
        val header = lines.getOrNull(profile.headerRows)?.let { split(it, profile.delimiter) } ?: return emptyList()
        val index = header.indexOfFirst { it.equals(column, ignoreCase = true) }
        if (index < 0) return emptyList()
        return lines.drop(profile.headerRows + 1).asSequence()
            .map { split(it, profile.delimiter).getOrNull(index).orEmpty() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(limit)
            .toList()
    }

    /** The kind the core books [word] under: its own rule, else the longest rule word it contains, else the default. */
    fun shownKind(profile: MappingProfile, word: String): RowKind =
        profile.kinds.map { (rule, kind) -> asciiLower(rule.trim()) to kind }
            .sortedByDescending { it.first.encodeToByteArray().size }
            .let { rules ->
                val w = asciiLower(word.trim())
                rules.firstOrNull { it.first == w } ?: rules.firstOrNull { it.first.isNotEmpty() && it.first in w }
            }?.second ?: profile.defaultKind

    /** [profile] with its rule for [word] set to [kind]. */
    fun withKind(profile: MappingProfile, word: String, kind: RowKind): MappingProfile {
        val w = asciiLower(word.trim())
        return profile.copy(kinds = profile.kinds.filterNot { asciiLower(it.first.trim()) == w } + (word to kind))
    }

    // The core folds ASCII letters only: "Ü" and "ü" are two words to it.
    private fun asciiLower(s: String): String =
        buildString(s.length) { for (c in s) append(if (c in 'A'..'Z') c + ('a' - 'A') else c) }

    fun kindOf(word: String): RowKind? {
        // "Übertrag" (a transfer, its direction unknown) holds "ertrag" (income).
        val w = word.lowercase().replace("übertrag", "").replace("uebertrag", "")
        return KIND_WORDS.firstOrNull { (k, _) -> k in w }?.second
    }

    private val MONEY_FIELDS = setOf("amount", "currency")

    /** "Value Date" is a day; "Original Amount" / "Original Currency" are not the booked ones. */
    private val NOT_MONEY = setOf("date", "datum", "original", "originalbetrag", "originalwährung")

    fun columnsOf(cells: List<String>): Map<String, String> {
        val used = mutableSetOf<String>()
        val out = mutableMapOf<String, String>()
        // Exact names first, then names holding a keyword as a word ("EUR
        // Amount") or ending a German compound ("Partnername").
        for (exact in listOf(true, false)) {
            for ((field, words) in COLUMN_WORDS) {
                if (field in out) continue
                val hit = cells.firstOrNull { cell ->
                    val c = cell.lowercase()
                    val tokens = c.split(Regex("[^\\p{L}0-9]+"))
                    cell !in used && !(field in MONEY_FIELDS && tokens.any { it in NOT_MONEY }) && words.any { w ->
                        if (exact) c == w else if (' ' in w) w in c else w in tokens || compoundEnd(tokens, w)
                    }
                } ?: continue
                out[field] = hit
                used += hit
            }
        }
        return out
    }

    // Short words ("art", "id") end too many unrelated compounds.
    private fun compoundEnd(tokens: List<String>, word: String): Boolean =
        word.length >= 4 && tokens.any { it.length > word.length && it.endsWith(word) }

    fun guess(lines: List<String>, id: String, name: String): MappingProfile {
        val delimiter = delimiterOf(lines)
        return guessAt(lines, id, name, delimiter, headerRowOf(lines, delimiter))
    }

    /**
     * [profile] read with another [delimiter] or header line: what still is the
     * guess made for the old ones is guessed again, what differs from it was
     * set by the user, a template or the suggestion and stays.
     */
    fun reread(lines: List<String>, profile: MappingProfile, delimiter: Char = profile.delimiter, headerRows: Int? = null): MappingProfile {
        val old = guessAt(lines, profile.id, profile.name, profile.delimiter, profile.headerRows)
        val row = headerRows
            ?: if (profile.headerRows == headerRowOf(lines, profile.delimiter)) headerRowOf(lines, delimiter) else profile.headerRows
        val new = guessAt(lines, profile.id, profile.name, delimiter, row)
        fun <T> pick(of: (MappingProfile) -> T): T = if (of(profile) == of(old)) of(new) else of(profile)
        val fields = profile.columns.keys + old.columns.keys + new.columns.keys
        val oldKinds = old.kinds.toMap()
        val setKinds = profile.kinds.filter { (word, kind) -> oldKinds[word] != kind }
        return profile.copy(
            delimiter = delimiter,
            headerRows = row,
            columns = fields.mapNotNull { field -> pick { it.columns[field] }?.let { field to it } }.toMap(),
            kinds = new.kinds.filter { (word, _) -> setKinds.none { it.first == word } } + setKinds,
            target = pick { it.target },
            defaultKind = pick { it.defaultKind },
            sign = pick { it.sign },
            bookCash = pick { it.bookCash },
        )
    }

    private fun guessAt(lines: List<String>, id: String, name: String, delimiter: Char, headerRows: Int): MappingProfile {
        val cells = split(lines.getOrElse(headerRows) { "" }, delimiter).filter { it.isNotEmpty() }
        val columns = columnsOf(cells)
        val target = when {
            "isin" in columns -> MappingTarget.SECURITIES
            "asset" in columns || "quantity" in columns -> MappingTarget.CRYPTO
            else -> MappingTarget.CASH
        }
        val base = MappingProfile(
            id = id,
            name = name,
            delimiter = delimiter,
            headerRows = headerRows,
            columns = columns,
            target = target,
            defaultKind = if ("kind" in columns) RowKind.IGNORE else RowKind.DEPOSIT,
            sign = SignMode.AS_IS,
            bookCash = target != MappingTarget.CRYPTO || "amount" in columns,
        )
        val kinds = kindWords(lines, base).mapNotNull { w -> kindOf(w)?.let { w to it } }
        // Broker files list magnitudes and let the kind say the direction.
        val sign = if ("kind" in columns && !hasNegativeAmounts(lines, base)) SignMode.BY_KIND else SignMode.AS_IS
        return base.copy(kinds = kinds, sign = sign)
    }

    /** Any amount cell written negative ("-5", "5-", "(5)", "€ -5", also with the typeset minus). */
    fun hasNegativeAmounts(lines: List<String>, profile: MappingProfile): Boolean {
        val column = profile.columns["amount"] ?: return false
        val header = lines.getOrNull(profile.headerRows)?.let { split(it, profile.delimiter) } ?: return false
        val index = header.indexOfFirst { it.equals(column, ignoreCase = true) }
        if (index < 0) return false
        return lines.drop(profile.headerRows + 1).any { line ->
            val cell = split(line, profile.delimiter).getOrNull(index).orEmpty()
            // A dash alone stands for "no amount".
            cell.any { it.isDigit() } && (cell.any { it == '-' || it == '\u2212' } || cell.startsWith('('))
        }
    }
}
