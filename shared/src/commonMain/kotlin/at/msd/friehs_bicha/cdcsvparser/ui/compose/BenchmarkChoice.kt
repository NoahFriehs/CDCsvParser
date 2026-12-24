package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.runtime.mutableStateOf
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs

/**
 * The one benchmark selection ("" = off), persisted: the value chart's
 * dashed line and the Performance card's comparison show the same symbol.
 * Both read and write here - a remembered copy per screen would keep the
 * old choice until the screen is rebuilt.
 */
object BenchmarkChoice {

    private val state by lazy { mutableStateOf(UiPrefs.chartBenchmark) }

    /** Read in composition: a change recomposes every reader. */
    val symbol: String get() = state.value

    fun set(symbol: String) {
        state.value = symbol
        UiPrefs.chartBenchmark = symbol
    }

    /** Reads the stored choice again (a wipe deleted it). */
    fun reload() {
        state.value = UiPrefs.chartBenchmark
    }
}
