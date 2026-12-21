package at.msd.friehs_bicha.cdcsvparser.core

/**
 * The core's plain-C entry (`nfcore.h`) as a platform binding: one verb
 * call and the static price. [CoreCodec] does all the marshalling; an
 * implementation only moves UTF-8 text across.
 */
interface CoreNative {

    /** Makes the library callable; false = the core is unavailable (logged). */
    fun load(): Boolean = true

    /** Runs [verb] with the UTF-8 [payload]; the UTF-8 result, null when none came back. Core thread only. */
    fun call(verb: String, payload: ByteArray): ByteArray?

    /** The static baseline EUR price (0.0 = unknown). Stateless and silent: any thread. */
    fun staticPrice(symbol: String): Double
}
