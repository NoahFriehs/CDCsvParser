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
        val keyed = Regex("""produceState(?:<[^=]*?>)?\((?:[^(){}]|\([^()]*\))*\bhistory\b\s*[,)]""")
        assertEquals(true, keyed.containsMatchIn("produceState<List<Int>?>(null, day, history) {"))
        assertEquals(false, keyed.containsMatchIn("produceState(day, history[symbol]) {"))
        assertEquals(emptyList<String>(), screens.filter { keyed.containsMatchIn(it.readText()) }.map { it.name }.toList())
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
