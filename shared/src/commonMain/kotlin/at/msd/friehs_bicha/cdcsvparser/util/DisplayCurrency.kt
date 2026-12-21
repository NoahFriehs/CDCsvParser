package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The currency amounts are SHOWN in. The core and every stored figure stay
 * EUR; text converts at the current rate, the parse screen's charts at
 * each bucket's own day ([fromEurOn]). Until a rate is known the display
 * stays EUR (no invented rate).
 */
object DisplayCurrency {

    /** The offered currencies, EUR (the core's own) first. */
    val CODES = listOf("EUR", "USD", "CHF", "GBP")

    data class State(
        val code: String = "EUR",
        /** Units of [code] per EUR now (1.0 for EUR). */
        val perEur: Double = 1.0,
        /** (epoch day, units per EUR), ascending; empty for EUR. */
        val daily: List<Pair<Long, Double>> = emptyList(),
    ) {
        private val dailyHash by lazy { daily.hashCode() }

        /** Changes whenever a chart drawn from this state must redraw. */
        val chartKey: String get() = code + perEur + "|" + dailyHash
    }

    private val _state = MutableStateFlow(State())

    /** Observed by screens so a switch re-renders them. */
    val state: StateFlow<State> = _state

    val code: String get() = _state.value.code
    val symbol: String get() = symbolOf(code)
    /** True when amounts are converted (a non-EUR display with a known rate). */
    val converting: Boolean get() = _state.value.code != "EUR"

    fun symbolOf(code: String): String = when (code) {
        "EUR" -> "€"
        "USD" -> "$"
        "GBP" -> "£"
        else -> code
    }

    /**
     * Sets the display from the FX cache's EUR-per-unit rate of [code]
     * ([eurPerUnit] null = no rate yet: the display stays EUR).
     */
    fun apply(code: String, eurPerUnit: Double?, eurPerUnitDaily: List<Pair<Long, Double>>) {
        _state.value = if (code == "EUR" || eurPerUnit == null || !(eurPerUnit > 0.0)) {
            State()
        } else {
            State(code, 1.0 / eurPerUnit, eurPerUnitDaily.filter { it.second > 0.0 }.map { it.first to 1.0 / it.second })
        }
    }

    fun fromEur(eur: Double): Double = eur * _state.value.perEur

    /** [eur] at the rate of [epochDay]: the last daily rate at or before it, else the first, else today's. */
    fun fromEurOn(eur: Double, epochDay: Long): Double {
        val s = _state.value
        if (s.code == "EUR") return eur
        val rate = s.daily.lastOrNull { it.first <= epochDay }?.second ?: s.daily.firstOrNull()?.second ?: s.perEur
        return eur * rate
    }
}
