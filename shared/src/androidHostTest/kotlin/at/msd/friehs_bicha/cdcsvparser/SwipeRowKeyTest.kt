package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A row that a swipe deletes holds its swipe state. Without `key(...)` in
 * its list the row below takes over that state when the first one goes, and
 * can be dismissed with it. Read from the sources, so a new list is covered.
 */
class SwipeRowKeyTest {

    @Test
    fun `every list of swipe rows is keyed`() {
        val root = listOf(File(SCREENS), File("..", SCREENS)).first { it.isDirectory }
        val sources = root.walk().filter { it.extension == "kt" }.associate { it.name to it.readText() }
        assertEquals("lists found - does the scan still read the sources?", true, sources.values.sumOf { lists(it).size } >= 7)
        assertEquals(emptyList<String>(), sources.flatMap { (name, text) -> unkeyed(name, text) })
    }

    @Test
    fun `the scan sees an unkeyed list, also through a row composable`() {
        val row = "@Composable\nprivate fun GoalRow(a: A) {\n EditableEntry(onEdit = {}) { }\n}\n"
        assertEquals(1, unkeyed("x", "fun a() { rows.forEach { r -> EditableEntry(r) } }").size)
        assertEquals(1, unkeyed("x", "fun a() { rows.forEach { r -> GoalRow(r) } }\n$row").size)
        assertEquals(0, unkeyed("x", "fun a() { rows.forEach { r -> key(r.id) { GoalRow(r) } } }\n$row").size)
        assertEquals(0, unkeyed("x", "fun a() { rows.forEach { r -> Text(r) } }\n$row").size)
    }

    private fun unkeyed(file: String, source: String): List<String> = lists(source)
        .filterNot { (_, body) -> "key(" in body.substringBefore(rowIn(source, body)!!) }
        .map { (at, _) -> "$file:${source.substring(0, at).count { it == '\n' } + 1}" }

    /** Where a `forEach` of [source] starts, with its body, for those that draw swipe rows. */
    private fun lists(source: String): List<Pair<Int, String>> = FOR_EACH.findAll(source)
        .map { it.range.first to source.substring(it.range.last + 1, blockEnd(source, it.range.last)) }
        .filter { (_, body) -> rowIn(source, body) != null }
        .toList()

    private fun rowIn(source: String, body: String): String? {
        val wrappers = FUNCTION.findAll(source)
            .filter { "EditableEntry(" in source.substring(it.range.last, blockEnd(source, source.indexOf(") {\n", it.range.last) + 2)) }
            .map { it.groupValues[1] + "(" }
        return (sequenceOf("EditableEntry(") + wrappers).filter { it in body }.minByOrNull { body.indexOf(it) }
    }

    private fun blockEnd(source: String, open: Int): Int {
        var depth = 0
        for (i in open until source.length) {
            if (source[i] == '{') depth++
            if (source[i] == '}' && --depth == 0) return i
        }
        return source.length
    }

    private companion object {
        const val SCREENS = "shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui"
        val FOR_EACH = Regex("""\.forEach \{""")
        val FUNCTION = Regex("""@Composable\n(?:private |internal )?fun (\w+Row)\(""")
    }
}
