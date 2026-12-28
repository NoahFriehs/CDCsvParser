package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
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

    /** The picked instrument's kind and name; a preset or an older choice has neither. */
    var kind: InstrumentKind? by mutableStateOf(storedKind())
        private set
    var name: String by mutableStateOf(UiPrefs.chartBenchmarkName)
        private set

    private fun storedKind() = Instrument.kindOf(UiPrefs.chartBenchmarkKind)

    fun set(symbol: String) = set(Instrument(symbol))

    fun set(instrument: Instrument) {
        kind = instrument.kind
        name = instrument.name
        state.value = instrument.symbol
        UiPrefs.chartBenchmarkKind = instrument.kind?.name.orEmpty()
        UiPrefs.chartBenchmarkName = instrument.name
        UiPrefs.chartBenchmark = instrument.symbol
    }

    /** Reads the stored choice again (a wipe deleted it). */
    fun reload() {
        kind = storedKind()
        name = UiPrefs.chartBenchmarkName
        state.value = UiPrefs.chartBenchmark
    }
}
