package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper

/** The text a card shows for a figure that cannot be known. */
const val UNKNOWN_VALUE = "–"

/** The prefix of a figure that rides an estimate. */
const val APPROX_PREFIX = "≈ "

/**
 * The overview cards with the priced zero-cost movements ([cost], all
 * wallets) joined into the money spent: invested = spent + transfers, P/L =
 * assets - invested. While a needed price history is still loading both
 * read "–"; movements before the history make both approximate ("≈").
 * The card shape (no crypto) has no movements.
 */
fun withTransferCost(data: ParseData, cost: TransferCost.Cost): ParseData {
    val spent = data.moneySpentEur ?: return data
    if (!cost.known) {
        return data.copy(
            moneySpent = UNKNOWN_VALUE,
            blendedMoneySpent = data.blendedMoneySpent?.let { UNKNOWN_VALUE },
            profitLoss = if (data.assetsEur == null) data.profitLoss else UNKNOWN_VALUE,
        )
    }
    if (cost.eur == 0.0 && cost.estimated == 0 && cost.unpriced == 0) return data
    val invested = spent + cost.eur
    val prefix = if (cost.estimated > 0 || cost.unpriced > 0) APPROX_PREFIX else ""
    return data.copy(
        moneySpent = prefix + StringHelper.formatAmountToString(invested),
        blendedMoneySpent = data.cardMoneySpentEur?.let { prefix + StringHelper.formatAmountToString(invested + it) },
        profitLoss = data.assetsEur?.let { prefix + StringHelper.formatAmountToString(it - invested) } ?: data.profitLoss,
        transferEstimated = cost.estimated,
        transferUnpriced = cost.unpriced,
    )
}
