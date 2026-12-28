package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Rules of the screens that only the sources show. */
class UiSourceRulesTest {

    private fun project(path: String) = listOf(File(path), File("..", path)).first { it.exists() }

    private val screens = project("shared/src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui").walk().filter { it.extension == "kt" }

    /** The shell draws the one host; a page with its own over the same state shows every message twice. */
    @Test
    fun `one snackbar host draws the messages`() {
        assertEquals(listOf("AppNavHost.kt"), screens.filter { "SnackbarHost(" in it.readText().replace("LocalSnackbarHost", "") }.map { it.name }.toList())
    }

    /**
     * A price pass publishes every few hundred ms: as a producer's key the map
     * cancels the calculation each time (`followHistory` is the way). An effect
     * that hands the map to a view model or a throttle may be keyed on it.
     */
    @Test
    fun `no producer is keyed on the whole price history`() {
        assertEquals(true, keyedOnHistory("produceState<List<Int>?>(null, day, history) {"))
        assertEquals(false, keyedOnHistory("produceState(day, history[symbol]) {"))
        assertEquals(true, keyedOnHistory("produceState(Triple(emptyList<Int>(), 0, f(g(1))), day, history) {"))
        assertEquals(true, keyedOnHistory("produceState(\":(\", key1 = model.history) {"))
        assertEquals(false, keyedOnHistory("produceState(of(day, history), day) {"))
        assertEquals(emptyList<String>(), screens.filter { keyedOnHistory(it.readText()) }.map { it.name }.toList())
    }

    private fun keyedOnHistory(source: String) = Regex("""\bproduceState\b""").findAll(source).any { call ->
        argumentsAt(source, call.range.last + 1).any { it.matches(Regex("""(\w+\s*=\s*)?([\w.?!]+\.)?history""")) }
    }

    /** The top-level arguments of the call whose type arguments or bracket start at [from]; brackets in a text do not count. */
    private fun argumentsAt(source: String, from: Int): List<String> {
        var at = from
        if (source.getOrNull(at) == '<') {
            var depth = 0
            do {
                if (source[at] == '<') depth++
                if (source[at] == '>' && source[at - 1] != '-') depth--
                at++
            } while (depth > 0 && at < source.length)
        }
        if (source.getOrNull(at) != '(') return emptyList()
        val call = source.substring(at).replace(Regex(""""(\\.|[^"\\\n])*"|'(\\.|[^'\\\n])+'"""), "_")
        val arguments = mutableListOf(StringBuilder())
        var depth = 0
        for (c in call) {
            if (c in ")]}" && --depth == 0) break
            if (c == ',' && depth == 1) arguments += StringBuilder() else if (depth > 0) arguments.last().append(c)
            if (c in "([{") depth++
        }
        return arguments.map { it.trim().toString() }
    }

    @Test
    fun `the notification channel is named like the app's page`() {
        fun text(file: String, key: String) =
            Regex("""name="$key">([^<]*)<""").find(project(file).readText())!!.groupValues[1]
        for (locale in listOf("", "-de")) {
            assertEquals(
                text("shared/src/commonMain/composeResources/values$locale/strings.xml", "alerts_section"),
                text("app/src/main/res/values$locale/strings.xml", "alert_channel_name"),
            )
        }
    }
}
