package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet

/** The groups the wallets screen shows one at a time. */
/** [CARD] = a merchant of a card export: spending, listed on the Spending screen and in no part of the Holdings. */
enum class WalletPart { CRYPTO, SECURITIES, CARD, CASH }

/** Securities booked as wallets keyed by their ISIN (Trade Republic, flatex). */
object Securities {
    private val isin = Regex("^[A-Z]{2}[A-Z0-9]{9}[0-9]$")
    private val tradeName = Regex(
        "^(?:Buy trade|Savings plan execution|Sell trade|Kauf|Sparplanausführung|Verkauf) " +
            "[A-Z]{2}[A-Z0-9]{9}[0-9] (.+?),? (?:quantity|Menge|Stück):",
    )

    /** The core's text for a flatex note: the name stands before the ISIN. */
    private val flatexName = Regex("^flatex (?:Kauf|Verkauf|Thesaurierung) (.+) [A-Z]{2}[A-Z0-9]{9}[0-9]$")

    fun isIsin(symbol: String): Boolean = isin.matches(symbol)

    /**
     * The fund / share name a trade description carries; null = none of them does.
     * Trade Republic's comes first: flatex shortens the name and writes it in capitals.
     */
    fun nameFrom(descriptions: List<String>): String? =
        firstName(tradeName, descriptions) ?: firstName(flatexName, descriptions)

    private fun firstName(pattern: Regex, descriptions: List<String>): String? =
        descriptions.firstNotNullOfOrNull { pattern.find(it)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty) }

    /** ISIN -> fund name for the security wallets whose trades name it. */
    fun fundNames(wallets: List<Wallet>): Map<String, String> =
        wallets.filter { isIsin(it.currencyType) }.mapNotNull { w ->
            nameFrom(w.transactions.map { it.description })?.let { w.currencyType to it }
        }.toMap()

    /** The label of [symbol]: the short fund name of a known ISIN, else the symbol. */
    fun label(symbol: String, names: Map<String, String>): String =
        names[symbol]?.let { shortName(it) } ?: symbol

    /** [symbol]'s entry in a filter list: the fund name with its ISIN, else the symbol. */
    fun listLabel(symbol: String, names: Map<String, String>): String =
        names[symbol]?.let { "${shortName(it, 32)} ($symbol)" } ?: symbol

    /**
     * [name] cut at a word boundary to fit a chip; "…" marks a cut. A
     * leading issuer ("Amundi Index Solutions - Amundi Core Stoxx …") is
     * dropped first: two funds of one issuer would otherwise both shorten
     * to the issuer. A PC window has room for the whole name.
     */
    fun shortName(name: String, max: Int = 22): String {
        val fund = name.substringAfter(" - ", "").ifBlank { name }
        return cut(fund, if (pcSettings != null) maxOf(max, PC_NAME) else max)
    }

    private const val PC_NAME = 60

    private fun cut(name: String, max: Int): String {
        if (name.length <= max) return name
        // One char past the limit: a word that ends exactly at it still fits.
        val head = name.take(max + 1)
        val cut = head.lastIndexOf(' ').takeIf { it >= max / 2 } ?: max
        return head.take(cut).trimEnd(' ', '-', ',') + "…"
    }
}

/** Which part a wallet of [currencyType] belongs to; a bank account ([isBank]) rides the card ledger and is cash. */
fun walletPartOf(currencyType: String, isCard: Boolean, isBank: Boolean = false): WalletPart = when {
    isBank -> WalletPart.CASH
    isCard -> WalletPart.CARD
    FiatCash.isFiat(currencyType) -> WalletPart.CASH
    Securities.isIsin(currencyType) -> WalletPart.SECURITIES
    else -> WalletPart.CRYPTO
}

/** A part's totals; [costEur] / [pnlEur] are null where cost means nothing (cash). */
data class PartSummary(
    val part: WalletPart,
    val valueEur: Double,
    val costEur: Double?,
    val pnlEur: Double?,
    /** Percent of the cost; null without a positive cost. */
    val pnlPercent: Double?,
    val wallets: Int,
    /** A wallet's cost is unknown (its price history still loading): no totals for cost or profit. */
    val costUnknown: Boolean = false,
    /** A wallet's cost rides an estimate: the totals are approximate. */
    val costEstimated: Boolean = false,
    /** A price in [valueEur] is an estimate. */
    val valueEstimated: Boolean = false,
    /** Holdings left out of [valueEur]: no price of them is known yet. */
    val unpriced: Int = 0,
    /** A currency below zero is left out of [valueEur], as in the net worth. */
    val negativeLeftOut: Boolean = false,
) {
    /** The value as text: unknown when no holding of the part has a price. */
    val valueText: String
        get() = if (unpriced > 0 && unpriced == wallets) UNKNOWN_VALUE else StringHelper.formatAmountToString(valueEur)
}

/**
 * The totals per present part, in display order. Outside (transfer
 * bookkeeping) wallets are left out: they mirror coins that left the app.
 */
fun partSummaries(rows: List<WalletRow>): List<PartSummary> =
    WalletPart.entries.filter { it != WalletPart.CARD }.mapNotNull { part ->
        val inPart = rows.filter { it.part == part && !it.isOutside }
        if (inPart.isEmpty()) return@mapNotNull null
        val value = inPart.sumOf { it.assetValue }
        val unpriced = inPart.count { it.unpriced }
        // Per currency, like [cashOnExchange]: euros below zero take nothing from the dollars.
        // An overdrawn bank account is a debt and counts with its sign.
        if (part == WalletPart.CASH) {
            val (banks, fiat) = inPart.partition { it.isBank }
            val balances = fiat.groupBy { it.currencyType }.values.map { rows -> rows.sumOf { it.assetValue } }
            return@mapNotNull PartSummary(
                part, balances.sumOf { it.coerceAtLeast(0.0) } + banks.sumOf { it.assetValue }, null, null, null, inPart.size,
                unpriced = unpriced, negativeLeftOut = balances.any { it <= -0.005 },
            )
        }
        if (inPart.any { it.costUnknown }) {
            return@mapNotNull PartSummary(part, value, null, null, null, inPart.size, costUnknown = true, unpriced = unpriced)
        }
        // A holding without a price yet would count as a total loss.
        val cost = inPart.filterNot { it.unpriced }.sumOf { it.costEur }
        val pnl = value - cost
        PartSummary(
            part, value, cost, pnl, if (cost > 0.0) pnl / cost * 100.0 else null, inPart.size,
            costEstimated = inPart.any { it.costEstimated },
            valueEstimated = inPart.any { it.priceEstimated },
            unpriced = unpriced,
        )
    }
