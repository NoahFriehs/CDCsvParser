package at.msd.friehs_bicha.cdcsvparser.app

/** What a ticker stands for: the same letters can be a coin and a company's share. */
enum class InstrumentKind { COIN, STOCK }

/**
 * A coin or a security the user follows or compares with. [kind] null = typed
 * without a pick (or stored before kinds existed): guessed from the ticker.
 */
data class Instrument(val symbol: String, val kind: InstrumentKind? = null, val name: String = "", val venue: String = "") {
    companion object {
        fun kindOf(token: String): InstrumentKind? = InstrumentKind.entries.firstOrNull { it.name == token }
    }
}
