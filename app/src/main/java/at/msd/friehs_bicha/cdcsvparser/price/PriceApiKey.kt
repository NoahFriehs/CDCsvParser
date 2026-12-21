package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import kotlin.concurrent.Volatile

/**
 * Price API key resolution. Precedence (one channel each):
 *
 * 1. the runtime key the user entered in Settings (DataStore),
 * 2. the build-time key - DEBUG builds pick it up from the gitignored
 *    root `local.properties` (`coingecko_api_key=` / `cryptocompare_api_key=`),
 *    RELEASE builds always carry `""`,
 * 3. keyless (both providers have a keyless mode).
 *
 * Blank/whitespace runtime values count as unset. Keys are only ever sent
 * to `*.coingecko.com` (header `x-cg-demo-api-key`) and
 * CryptoCompare / CoinDesk (`*.cryptocompare.com`, `*.coindesk.com`, query
 * `api_key`) - never to any other host
 * and never to any log.
 */
object PriceApiKey {

    /** The build-time keys (step 2), set by the app at start; "" until then. */
    @Volatile
    var builtInCoinGecko: String = ""

    @Volatile
    var builtInCryptoCompare: String = ""

    /** Pure precedence function (JVM-tested). */
    fun resolve(runtime: String, buildTime: String): String =
        if (runtime.isNotBlank()) runtime.trim() else buildTime

    /** Effective CoinGecko key ("" = keyless). */
    fun coinGeckoKey(): String =
        resolve(ServicePrefs.coinGeckoApiKey, builtInCoinGecko)

    /** Effective CryptoCompare key ("" = no deep history source). */
    fun cryptoCompareKey(): String =
        resolve(ServicePrefs.cryptoCompareApiKey, builtInCryptoCompare)
}
