package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether the user's data may be written to this device ("Keep no data on
 * this device", off by default). Every writer of it goes through one of the
 * gates that ask here: the core (its saves and its log), the import files
 * ([SessionFiles]), the settings that name them ([PreferenceStore]), the app
 * log and the widget snapshots. Settings, keys, the sign-in and the price
 * caches are not the user's data in this sense and stay.
 */
object LocalData {
    private val state = MutableStateFlow(true)

    val states: StateFlow<Boolean> = state

    val keeps: Boolean get() = state.value

    /** Reads the stored choice (process start, before the first import or log line). */
    fun load() = set(!StartupPrefs.keepNothing)

    internal fun set(value: Boolean) {
        state.value = value
    }
}
