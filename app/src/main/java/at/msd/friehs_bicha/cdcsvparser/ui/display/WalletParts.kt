package at.msd.friehs_bicha.cdcsvparser.ui.display

/** The groups the wallets screen shows one at a time. */
enum class WalletPart { CRYPTO, SECURITIES, CARD, CASH }

/** Securities booked as wallets keyed by their ISIN (Trade Republic). */
object Securities {
    private val isin = Regex("^[A-Z]{2}[A-Z0-9]{9}[0-9]$")
    private val tradeName = Regex(
        "^(?:Buy trade|Savings plan execution|Sell trade|Kauf|Sparplanausführung|Verkauf) " +
            "[A-Z]{2}[A-Z0-9]{9}[0-9] (.+?),? (?:quantity|Menge|Stück):",
    )

    fun isIsin(symbol: String): Boolean = isin.matches(symbol)

    /** The fund / share name a trade description carries; null = none of them does. */
    fun nameFrom(descriptions: List<String>): String? =
        descriptions.firstNotNullOfOrNull { tradeName.find(it)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty) }

    /** [name] cut at a word boundary to fit a chip; "…" marks a cut. */
    fun shortName(name: String, max: Int = 22): String {
        if (name.length <= max) return name
        // One char past the limit: a word that ends exactly at it still fits.
        val head = name.take(max + 1)
        val cut = head.lastIndexOf(' ').takeIf { it >= max / 2 } ?: max
        return head.take(cut).trimEnd(' ', '-', ',') + "…"
    }
}

/** Which part a wallet of [currencyType] belongs to. */
fun walletPartOf(currencyType: String, isCard: Boolean): WalletPart = when {
    isCard -> WalletPart.CARD
    currencyType == "EUR" -> WalletPart.CASH
    Securities.isIsin(currencyType) -> WalletPart.SECURITIES
    else -> WalletPart.CRYPTO
}

/** A part's totals; [costEur] / [pnlEur] are null where cost means nothing (cash, card). */
data class PartSummary(
    val part: WalletPart,
    val valueEur: Double,
    val costEur: Double?,
    val pnlEur: Double?,
    /** Percent of the cost; null without a positive cost. */
    val pnlPercent: Double?,
    val wallets: Int,
)

/**
 * The totals per present part, in display order. Outside (transfer
 * bookkeeping) wallets are left out: they mirror coins that left the app.
 */
fun partSummaries(rows: List<WalletRow>): List<PartSummary> =
    WalletPart.entries.mapNotNull { part ->
        val inPart = rows.filter { it.part == part && !it.isOutside }
        if (inPart.isEmpty()) return@mapNotNull null
        val value = inPart.sumOf { it.assetValue }
        // The card part is spending: shown as the amount spent.
        if (part == WalletPart.CARD) return@mapNotNull PartSummary(part, kotlin.math.abs(value), null, null, null, inPart.size)
        if (part == WalletPart.CASH) return@mapNotNull PartSummary(part, value, null, null, null, inPart.size)
        // A holding without a price yet would count as a total loss.
        val cost = inPart.filterNot { it.unpriced }.sumOf { it.costEur }
        val pnl = value - cost
        PartSummary(part, value, cost, pnl, if (cost > 0.0) pnl / cost * 100.0 else null, inPart.size)
    }
