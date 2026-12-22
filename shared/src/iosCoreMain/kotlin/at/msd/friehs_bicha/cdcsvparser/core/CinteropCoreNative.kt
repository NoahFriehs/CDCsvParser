package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.cstr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.usePinned
import nfcore.nfc_call
import nfcore.nfc_free
import nfcore.nfc_static_price
import platform.posix.strlen

internal actual val coreNative: CoreNative = CinteropCoreNative

/** The iOS [CoreNative]: the core's plain-C header, linked into the app. */
@OptIn(ExperimentalForeignApi::class)
object CinteropCoreNative : CoreNative {

    override fun call(verb: String, payload: ByteArray): ByteArray? {
        // C reads up to a NUL the payload does not carry.
        val terminated = payload.copyOf(payload.size + 1)
        val result = terminated.usePinned { nfc_call(verb.cstr, it.addressOf(0)) } ?: return null
        return try {
            result.readBytes(strlen(result).toInt())
        } finally {
            nfc_free(result)
        }
    }

    override fun staticPrice(symbol: String): Double = nfc_static_price(symbol)
}
