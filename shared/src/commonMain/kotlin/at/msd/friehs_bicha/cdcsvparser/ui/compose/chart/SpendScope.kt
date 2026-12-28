package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

/**
 * Which ledger the overview's money-spent tile covers. What went into the
 * portfolio is no spending: it has its own tile. No Android imports on
 * purpose (JVM-tested).
 */
enum class SpendScope {
    /** The card payments, less their refunds. */
    CARD,

    /** A bank account's payments (its credits are no refunds). */
    BANK,
}

/**
 * Pure (JVM-tested) resolution of the money-spent tile: ONE number. With
 * both ledgers in the model the chips ([scopes]) pick the one shown; there
 * is no sum over them here (the Spending screen has it). [scope] and [text]
 * are null when the model has no spending: no tile.
 */
data class SpendCard(
    val scope: SpendScope?,
    val text: String?,
    /** The selectable scopes, in chip order (empty = no chips). */
    val scopes: List<SpendScope> = emptyList(),
) {
    val chipVisible: Boolean get() = scopes.isNotEmpty()

    companion object {
        /**
         * @param cardText the cards' number; null without card payments
         * @param bankText the bank accounts' number; null without one
         * @param requested the chip selection; null = none yet. One whose
         *   scope has no number (it outlives a model change) falls back to
         *   the first present scope.
         */
        fun resolve(cardText: String?, bankText: String?, requested: SpendScope?): SpendCard {
            val texts = listOf(SpendScope.CARD to cardText, SpendScope.BANK to bankText).filter { it.second != null }
            val shown = texts.firstOrNull { it.first == requested } ?: texts.firstOrNull()
            return SpendCard(shown?.first, shown?.second, if (texts.size > 1) texts.map { it.first } else emptyList())
        }
    }
}
