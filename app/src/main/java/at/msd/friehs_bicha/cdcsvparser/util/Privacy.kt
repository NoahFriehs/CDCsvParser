package at.msd.friehs_bicha.cdcsvparser.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Privacy mode: every money amount and quantity on screen shows as [MASK];
 * percentages, dates, names and counts stay. Display-only - the core,
 * the export and the notifications keep the real figures. Snapshot state,
 * so a composable that formats an amount recomposes on a toggle by itself.
 */
object Privacy {
    const val MASK = "••••"

    var hidden by mutableStateOf(false)
        private set

    fun set(value: Boolean) {
        hidden = value
    }

    /** [text], or the mask while privacy mode is on. */
    fun mask(text: String): String = if (hidden) MASK else text
}
