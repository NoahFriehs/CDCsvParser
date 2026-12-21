package at.msd.friehs_bicha.cdcsvparser.price

import kotlin.concurrent.Volatile

/**
 * The auth circuit of a keyed API: once the service rejects a key, calls
 * with that key are skipped; a different key (the user entered a new one,
 * or removed it) reopens the circuit. Remembering the KEY rather than a
 * plain "broken" flag keeps a fresh key from being wedged for the session.
 */
internal class KeyCircuit {
    @Volatile
    private var rejectedKey: String? = null

    fun isOpen(key: String): Boolean = key != rejectedKey

    fun reject(key: String) {
        rejectedKey = key
    }

    companion object {
        fun isAuthRejection(code: Int): Boolean = code == 401 || code == 403
    }
}
