package at.msd.friehs_bicha.cdcsvparser.app.networth

import kotlin.math.abs

/**
 * Where today's net worth came from, over the whole history: own money,
 * rewards, dividends and interest, price gains, the bank balance and the
 * other assets → everything together → the net worth, price losses and
 * debts. The price result is the rest between today's value and the named
 * parts, so both sides are equal and every gap in the data is inside it.
 *
 * No euro is in two parts: the money put in ([ReturnSeriesBuilder]'s `CF`)
 * holds the income that arrived as cash, which is taken out of it here, and
 * never a reward, which counts at its day's price. Pure.
 */
object NetWorthOrigin {

    enum class Part { OWN, REWARDS, INCOME, GAIN, BANK, ASSETS, UNKNOWN, NET, LOSS, LIABILITIES, PAID_OUT }

    /** The three groups a tapped part splits into; the cash has no price result. */
    data class Split(val cryptoEur: Double, val securitiesEur: Double, val cashEur: Double) {
        val total: Double get() = cryptoEur + securitiesEur + cashEur
    }

    data class Figures(
        /** Coins, securities and cash in the portfolio, as the net worth counts them today. */
        val portfolioEur: Double,
        /** The money put in, income that arrived as cash included. */
        val putIn: Split,
        val rewards: Split,
        /** Dividends and interest after tax. */
        val incomeEur: Double,
        /** Holdings with a price of today and none before: neither gain nor money known to be put in. */
        val unknownEur: Double,
        /** Today's value of the coins and of the securities. */
        val cryptoEur: Double,
        val securitiesEur: Double,
        /** The bank accounts and the cash entered at brokers, signed. */
        val bankEur: Double,
        val assetsEur: Double,
        val liabilitiesEur: Double,
        /** A share of the old days that matters rides estimated prices. */
        val estimated: Boolean,
    )

    data class Origin(
        val own: Split,
        val rewards: Split,
        val incomeEur: Double,
        /** Negative = a loss. */
        val prices: Split,
        val model: SankeyModel,
        val estimated: Boolean,
    )

    /** The nodes carry their [Part]'s name as id and label: the screen names them, so they follow its language. */
    fun build(figures: Figures): Origin? {
        // More tax than dividends (an accumulating fund), or rewards taken back: no source of money and no part of
        // the right side either, so it lowers the price result, which holds what nothing else names.
        val f = figures.copy(
            incomeEur = figures.incomeEur.coerceAtLeast(0.0),
            rewards = figures.rewards.takeIf { it.total >= 0.0 } ?: Split(0.0, 0.0, 0.0),
        )
        val own = f.putIn.copy(cashEur = f.putIn.cashEur - f.incomeEur)
        val result = f.portfolioEur - own.total - f.rewards.total - f.incomeEur - f.unknownEur
        val crypto = f.cryptoEur - f.putIn.cryptoEur - f.rewards.cryptoEur
        // What the two do not explain (the unknown part, a cent of rounding) stays with the securities or the coins, whichever is held.
        val prices = if (f.securitiesEur != 0.0 || f.putIn.securitiesEur != 0.0) {
            Split(crypto, result - crypto, 0.0)
        } else {
            Split(result, 0.0, 0.0)
        }
        val ins = listOf(
            Part.OWN to own.total, Part.REWARDS to f.rewards.total, Part.INCOME to f.incomeEur, Part.GAIN to result,
            Part.UNKNOWN to f.unknownEur, Part.BANK to f.bankEur, Part.ASSETS to f.assetsEur,
        ).filter { it.second >= CENT }
        val total = ins.sumOf { it.second }
        if (total <= 0.0) return null
        val net = f.portfolioEur + f.bankEur + f.assetsEur - f.liabilitiesEur
        // Debt above the assets has no diagram on the page.
        if (net < 0.0) return null
        val outs = listOf(
            Part.NET to net, Part.LOSS to -result, Part.LIABILITIES to f.liabilitiesEur + (-f.bankEur).coerceAtLeast(0.0),
            Part.PAID_OUT to -own.total,
        ).filter { it.second >= CENT }
        fun node(part: Part, eur: Double, column: Int) = SankeyNode(part.name, part.name, eur, column, kindOf(part))
        val left = ins.map { (part, eur) -> node(part, eur, 0) }
        val right = outs.map { (part, eur) -> node(part, eur, 2) }
        val model = SankeyModel(
            nodes = left + SankeyNode(HUB, HUB, total, 1, SankeyKind.TOTAL) + right,
            links = left.map { SankeyLink(it.id, HUB, it.value) } + right.map { SankeyLink(HUB, it.id, it.value) },
            assetsTotal = total,
        )
        return Origin(own, f.rewards, f.incomeEur, prices, model, f.estimated)
    }

    /** The split of a tapped part; null = it has none, or only one group. */
    fun splitOf(origin: Origin, ids: List<String>): Pair<Part, Split>? {
        val part = Part.entries.firstOrNull { it.name in ids } ?: return null
        val split = when (part) {
            Part.OWN, Part.PAID_OUT -> origin.own
            Part.REWARDS -> origin.rewards
            Part.GAIN, Part.LOSS -> origin.prices
            else -> return null
        }
        val groups = listOf(split.cryptoEur, split.securitiesEur, split.cashEur).count { abs(it) >= CENT }
        return if (groups < 2) null else part to split
    }

    private fun kindOf(part: Part): SankeyKind = when (part) {
        Part.OWN -> SankeyKind.INVEST
        Part.REWARDS, Part.INCOME, Part.GAIN -> SankeyKind.INCOME
        Part.BANK -> SankeyKind.CASH
        Part.NET -> SankeyKind.NET
        Part.LOSS, Part.LIABILITIES -> SankeyKind.LIABILITY
        Part.ASSETS -> SankeyKind.OTHER_ASSETS
        Part.UNKNOWN, Part.PAID_OUT -> SankeyKind.OTHER
    }

    private const val HUB = "hub"
    private const val CENT = 0.005
}
