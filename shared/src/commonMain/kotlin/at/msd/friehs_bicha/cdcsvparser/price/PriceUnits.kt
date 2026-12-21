package at.msd.friehs_bicha.cdcsvparser.price

/**
 * Assets held in a unit no price source quotes: each is priced as another
 * ticker times a factor. Bitpanda books gold (XAU) in grams; every gold
 * coin and pair (PAX Gold, Kraken's PAXGEUR) is one troy ounce.
 */
object PriceUnits {
    private const val GRAMS_PER_TROY_OUNCE = 31.1034768

    /** held ticker -> (the ticker the sources quote, quoted units per held unit) */
    private val UNITS = mapOf("XAU" to ("PAXG" to 1.0 / GRAMS_PER_TROY_OUNCE))

    /** The ticker to ask the sources for [symbol]; null = [symbol] itself. */
    fun quotedAs(symbol: String): String? = UNITS[symbol.uppercase()]?.first

    /** A quoted price as the price of one held unit of [symbol]. */
    fun toHeldUnit(symbol: String, quoted: Double): Double = quoted * (UNITS[symbol.uppercase()]?.second ?: 1.0)
}
