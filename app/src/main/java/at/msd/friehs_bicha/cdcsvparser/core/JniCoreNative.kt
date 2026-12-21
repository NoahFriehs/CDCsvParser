package at.msd.friehs_bicha.cdcsvparser.core

/**
 * The Android [CoreNative]: the two JNI entries of the app's native
 * library. Text crosses as UTF-8 bytes - the JNI string calls use Modified
 * UTF-8, which splits a 4-byte character into two surrogates.
 */
object JniCoreNative : CoreNative {

    override fun call(verb: String, payload: ByteArray): ByteArray? = nativeCall(verb.encodeToByteArray(), payload)

    override fun staticPrice(symbol: String): Double = nativeStaticPrice(symbol.encodeToByteArray())

    private external fun nativeCall(verb: ByteArray, payload: ByteArray): ByteArray?

    private external fun nativeStaticPrice(symbol: ByteArray): Double
}
