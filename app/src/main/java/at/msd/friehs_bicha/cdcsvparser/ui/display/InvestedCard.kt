package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper

/** The text a card shows for a figure that cannot be known. */
const val UNKNOWN_VALUE = "–"

/**
 * The overview cards with the priced zero-cost movements ([cost], all
 * wallets) joined into the money spent: invested = spent + transfers, P/L =
 * assets - invested. An unknown cost blanks both instead of showing the
 * purchases alone. The card shape (no crypto) has no movements.
 */
fun withTransferCost(data: ParseData, cost: TransferCost.Cost): ParseData {
    val spent = data.moneySpentEur ?: return data
    if (!cost.known) {
        return data.copy(
            moneySpent = UNKNOWN_VALUE,
            blendedMoneySpent = data.blendedMoneySpent?.let { UNKNOWN_VALUE },
            profitLoss = if (data.assetsEur == null) data.profitLoss else UNKNOWN_VALUE,
            transferCostUnknown = cost.unpriced > 0,
        )
    }
    if (cost.eur == 0.0) return data
    val invested = spent + cost.eur
    return data.copy(
        moneySpent = StringHelper.formatAmountToString(invested),
        blendedMoneySpent = data.cardMoneySpentEur?.let { StringHelper.formatAmountToString(invested + it) },
        profitLoss = data.assetsEur?.let { StringHelper.formatAmountToString(it - invested) } ?: data.profitLoss,
    )
}
