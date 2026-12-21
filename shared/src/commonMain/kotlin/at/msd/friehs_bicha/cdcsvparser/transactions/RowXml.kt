package at.msd.friehs_bicha.cdcsvparser.transactions

/**
 * The row XML the app and the core exchange: one root element holding one
 * text-only element per field.
 *
 * [write] produces what Android's XmlSerializer (KXml) wrote, byte for byte:
 * the same declaration, no indentation, `& < >` escaped, a character outside
 * the BMP as a numeric reference, and a character XML cannot hold refused.
 * [read] takes what the core prints (rapidxml escapes all five predefined
 * entities, indents with tabs) and reports each element's leading text, as
 * the pull parser's TEXT events did.
 */
object RowXml {

    private const val DECLARATION = "<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>"

    /** [fields] (name to text) under [root]; an empty text is written as `<name></name>`. */
    fun write(root: String, fields: List<Pair<String, String>>): String {
        val out = StringBuilder(DECLARATION.length + 64 + fields.sumOf { it.first.length * 2 + it.second.length + 5 })
        out.append(DECLARATION).append('<').append(root).append('>')
        for ((name, text) in fields) {
            out.append('<').append(name).append('>')
            escape(text, out)
            out.append("</").append(name).append('>')
        }
        out.append("</").append(root).append('>')
        return out.toString()
    }

    private fun escape(text: String, out: StringBuilder) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '&' -> out.append("&amp;")
                c == '<' -> out.append("&lt;")
                c == '>' -> out.append("&gt;")
                c == '\n' || c == '\r' || c == '\t' -> out.append(c)
                c in ' '..'퟿' || c in ''..'�' -> out.append(c)
                c.isHighSurrogate() && i + 1 < text.length -> {
                    val low = text[i + 1]
                    require(low.isLowSurrogate()) { "Bad surrogate pair (U+${c.code.hex()} U+${low.code.hex()})" }
                    val codePoint = ((c.code - 0xD800) shl 10) + (low.code - 0xDC00) + 0x10000
                    out.append("&#").append(codePoint).append(';')
                    i++
                }
                else -> throw IllegalArgumentException("Illegal character (U+${c.code.hex()})")
            }
            i++
        }
    }

    private fun Int.hex() = toString(16).padStart(4, '0')

    /**
     * Calls [field] with each element's name and the text right after its
     * start tag (up to the next tag; comments skipped, CDATA kept), in
     * document order. An element without such text is not reported; the
     * root's own leading text (the core's indentation) is.
     *
     * @throws IllegalArgumentException for text that is not well-formed enough to read
     */
    fun read(xml: String, field: (name: String, text: String) -> Unit) {
        var i = 0
        val n = xml.length
        // The element whose leading text is being read; null after an end tag.
        var open: String? = null
        val text = StringBuilder()

        fun flush() {
            val name = open
            if (name != null && text.isNotEmpty()) field(name, text.toString())
            text.setLength(0)
        }

        while (i < n) {
            val c = xml[i]
            if (c != '<') {
                if (open == null) {
                    i++
                    continue
                }
                i = readChars(xml, i, text)
                continue
            }
            when {
                xml.startsWith("<!--", i) -> i = after(xml, "-->", i + 4)
                xml.startsWith("<![CDATA[", i) -> {
                    val end = xml.indexOf("]]>", i + 9)
                    require(end >= 0) { "Unclosed CDATA at $i" }
                    if (open != null) text.append(xml, i + 9, end)
                    i = end + 3
                }
                xml.startsWith("<?", i) -> i = after(xml, "?>", i + 2)
                xml.startsWith("<!", i) -> i = after(xml, ">", i + 2)
                xml.startsWith("</", i) -> {
                    flush()
                    open = null
                    i = after(xml, ">", i + 2)
                }
                else -> {
                    flush()
                    var j = i + 1
                    while (j < n && !xml[j].isWhitespace() && xml[j] != '/' && xml[j] != '>') j++
                    val name = xml.substring(i + 1, j)
                    require(name.isNotEmpty()) { "Empty tag name at $i" }
                    // Skip attributes (none are written), honouring quotes.
                    var quote = 0.toChar()
                    while (j < n) {
                        val d = xml[j]
                        if (quote != 0.toChar()) {
                            if (d == quote) quote = 0.toChar()
                        } else if (d == '"' || d == '\'') {
                            quote = d
                        } else if (d == '>') {
                            break
                        }
                        j++
                    }
                    require(j < n) { "Unclosed tag <$name" }
                    open = if (xml[j - 1] == '/') null else name
                    i = j + 1
                }
            }
        }
        flush()
    }

    /** The index after [end], searched from [from]. */
    private fun after(xml: String, end: String, from: Int): Int {
        val at = xml.indexOf(end, from)
        require(at >= 0) { "Unclosed markup before $from" }
        return at + end.length
    }

    /** Appends character data from [start] up to the next '<' (references decoded, line ends normalized). */
    private fun readChars(xml: String, start: Int, out: StringBuilder): Int {
        var i = start
        val n = xml.length
        while (i < n) {
            val c = xml[i]
            when (c) {
                '<' -> return i
                '&' -> {
                    val semi = xml.indexOf(';', i + 1)
                    require(semi > i + 1) { "Unterminated reference at $i" }
                    appendReference(xml.substring(i + 1, semi), out)
                    i = semi + 1
                }
                '\r' -> {
                    out.append('\n')
                    i += if (i + 1 < n && xml[i + 1] == '\n') 2 else 1
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return i
    }

    private fun appendReference(name: String, out: StringBuilder) {
        when (name) {
            "amp" -> out.append('&')
            "lt" -> out.append('<')
            "gt" -> out.append('>')
            "quot" -> out.append('"')
            "apos" -> out.append('\'')
            else -> {
                require(name.startsWith("#")) { "Unknown entity &$name;" }
                val code = if (name.startsWith("#x")) name.substring(2).toIntOrNull(16) else name.substring(1).toIntOrNull()
                require(code != null && code in 0..0x10FFFF) { "Bad character reference &$name;" }
                if (code < 0x10000) {
                    out.append(code.toChar())
                } else {
                    val v = code - 0x10000
                    out.append((0xD800 + (v shr 10)).toChar()).append((0xDC00 + (v and 0x3FF)).toChar())
                }
            }
        }
    }
}
