package at.msd.friehs_bicha.cdcsvparser.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Screen protection: while a protected screen (Overview, Net worth) is
 * shown, the window carries FLAG_SECURE - no screenshots, a blank
 * recent-apps thumbnail. A Settings switch, on by default. Snapshot
 * state, so a protected screen follows a toggle without a restart.
 */
object SecureScreens {
    var enabled by mutableStateOf(true)
        private set

    fun set(value: Boolean) {
        enabled = value
    }
}

/**
 * Counts the protected screens currently composed in one window. During a
 * navigation both the leaving and the arriving screen are composed, and
 * the leaving one is disposed last - a plain on/off would clear the flag
 * the arriving screen still needs. The flag goes on with the first holder
 * and off with the last.
 */
class SecureFlagCounter {
    private var holders = 0

    /** True when this acquire must set the flag. */
    fun acquire(): Boolean = holders++ == 0

    /** True when this release must clear the flag. */
    fun release(): Boolean {
        check(holders > 0) { "release without acquire" }
        return --holders == 0
    }
}
