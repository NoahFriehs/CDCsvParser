package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A `Row` measures its unweighted children first: a long value next to a
 * weighted label takes the whole width, and the label runs down the screen
 * letter by letter. Every text beside a weighted sibling therefore carries
 * `rowValue()` (a width cap) or a weight of its own, and a label / value row
 * spread by `SpaceBetween` weights its label. Read from the sources, so a
 * new row on any screen is covered.
 */
class RowLayoutTest {

    private class Call(val name: String, val args: String, val body: String) {
        val bounded get() = "weight(" in args || "rowValue(" in args
    }

    @Test
    fun `no value can squeeze its label`() {
        val root = listOf(File(SCREENS), File("..", SCREENS)).first { it.isDirectory }
        val files = root.walk().filter { it.extension == "kt" }.toList()
        val rows = files.sumOf { ROW.findAll(it.readText()).count() }
        assertEquals("rows found - does the scan still read the sources?", true, rows > 50)
        assertEquals(emptyList<String>(), files.flatMap { unboundedRows(it.name, it.readText()) })
    }

    @Test
    fun `the scan sees the broken shapes and accepts the bounded ones`() {
        fun found(row: String) = unboundedRows("x", "fun a() { $row }").size
        assertEquals(1, found("Row { Text(label, Modifier.weight(1f)) Text(value) }"))
        assertEquals(1, found("Row(a) { Column(modifier = Modifier.weight(1f)) { Text(l) } if (x) { Text(\")\") } }"))
        assertEquals(1, found("Row { Text(label, Modifier.weight(1f)) Column { Text(value) } }"))
        assertEquals(1, found("Row(horizontalArrangement = Arrangement.SpaceBetween) { Text(label) Text(value) }"))
        assertEquals(0, found("Row { Text(label, Modifier.weight(1f)) Text(value, Modifier.rowValue()) Icon(i) }"))
        assertEquals(0, found("Row { Icon(i) Text(label) }"))
    }

    private fun unboundedRows(file: String, source: String): List<String> = ROW.findAll(source).mapNotNull { m ->
        var i = m.range.last + 1
        val args = if (source[i] == '(') source.substring(i, end(source, i) + 1).also { i += it.length } else ""
        while (source[i].isWhitespace()) i++
        if (source[i] != '{') return@mapNotNull null
        val children = calls(source.substring(i + 1, end(source, i)))
        val texts = children.filter { it.name == "Text" || (it.name == "Column" && "Text" in it.body) }
        val broken = when {
            children.any { "weight(" in it.args } -> texts.any { !it.bounded }
            else -> "SpaceBetween" in args && texts.size > 1
        }
        if (broken) "$file:${source.substring(0, m.range.first).count { it == '\n' } + 1}" else null
    }.toList()

    /** The composable calls directly in [body] (through if / let blocks, not inside other composables). */
    private fun calls(body: String): List<Call> {
        val out = ArrayList<Call>()
        var i = 0
        while (i < body.length) {
            val skipped = skipText(body, i)
            if (skipped > i) {
                i = skipped
                continue
            }
            val m = if (i == 0 || !(body[i - 1].isLetterOrDigit() || body[i - 1] == '.')) CALL.matchAt(body, i) else null
            if (m == null) {
                i++
                continue
            }
            i = m.range.last + 1
            var args = ""
            if (body[i] == '(') args = body.substring(i, end(body, i) + 1).also { i += it.length }
            var next = i
            while (next < body.length && body[next] == ' ') next++
            var inner = ""
            if (next < body.length && body[next] == '{') {
                inner = body.substring(next, end(body, next) + 1)
                i = next + inner.length
            }
            out += Call(m.groupValues[1], args, inner)
        }
        return out
    }

    /** The index of the bracket closing the one at [start]. */
    private fun end(s: String, start: Int): Int {
        val open = s[start]
        val close = if (open == '(') ')' else '}'
        var depth = 0
        var i = start
        while (i < s.length) {
            val skipped = skipText(s, i)
            if (skipped > i) {
                i = skipped
                continue
            }
            if (s[i] == open) depth++
            if (s[i] == close && --depth == 0) return i
            i++
        }
        error("unbalanced $open")
    }

    /** Past a string or a line comment that starts at [i], else [i]. */
    private fun skipText(s: String, i: Int): Int = when {
        s.startsWith("//", i) -> s.indexOf('\n', i).let { if (it < 0) s.length else it }
        s[i] == '"' -> {
            var j = i + 1
            while (s[j] != '"') j += if (s[j] == '\\') 2 else 1
            j + 1
        }
        else -> i
    }

    private companion object {
        const val SCREENS = "shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui"
        val ROW = Regex("""(?<![\w.])Row\s*(?=[({])""")
        val CALL = Regex("""([A-Z]\w*)\s*(?=[({])""")
    }
}
