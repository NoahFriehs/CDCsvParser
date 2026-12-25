package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An effect runs once per key: a core read in it that gives up on a busy
 * core leaves the old figure standing until the screen is opened again.
 * Effects read through `coreAnswer`, which asks again. Read from the
 * sources, so a new screen is covered.
 */
class EffectReadsTest {

    @Test
    fun `no effect gives up on a busy core`() {
        val root = listOf(File(SCREENS), File("..", SCREENS)).first { it.isDirectory }
        val sources = root.walk().filter { it.extension == "kt" }.associate { it.name to it.readText() }
        assertTrue("effects found - does the scan still read the sources?", sources.values.sumOf { effects(it).size } >= 40)
        assertEquals(emptyList<String>(), sources.flatMap { (name, text) -> givingUp(name, text) })
    }

    @Test
    fun `the scan sees a read in both kinds of effect, and no read outside one`() {
        assertEquals(1, givingUp("x", "val a by produceState<A?>(null, key(b)) { value = coreOrBusy { c() } ?: value }").size)
        assertEquals(1, givingUp("x", "LaunchedEffect(rememberModelPost()) { if (a) { coreOrBusy { c() } } }").size)
        assertEquals(0, givingUp("x", "LaunchedEffect(a) { coreAnswer { c() } }\nfun save() { coreOrBusy { c() } }").size)
    }

    private fun givingUp(file: String, source: String): List<String> = effects(source).flatMap { (at, body) ->
        ONE_TRY.findAll(body).map { "$file:${source.substring(0, at + it.range.first).count { c -> c == '\n' } + 1}" }
    }

    /** Every effect's block with where it starts. */
    private fun effects(source: String): List<Pair<Int, String>> = EFFECT.findAll(source).mapNotNull {
        val open = blockEnd(source, it.range.last, '(', ')') + 1
        val brace = source.indexOf('{', open).takeIf { b -> b >= 0 && source.substring(open, b).isBlank() } ?: return@mapNotNull null
        brace to source.substring(brace, blockEnd(source, brace, '{', '}'))
    }.toList()

    private fun blockEnd(source: String, open: Int, up: Char, down: Char): Int {
        var depth = 0
        for (i in open until source.length) {
            if (source[i] == up) depth++
            if (source[i] == down && --depth == 0) return i
        }
        return source.length
    }

    private companion object {
        const val SCREENS = "shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui"
        val EFFECT = Regex("""\b(?:LaunchedEffect|produceState(?:<[^(]*>)?)\(""")
        val ONE_TRY = Regex("""\b(?:coreOrBusy|orBusy) \{""")
    }
}
