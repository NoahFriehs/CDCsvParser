package at.msd.friehs_bicha.cdcsvparser.ui.compose

/**
 * The scope of the parse-screen money-spent card: which outflow ledger
 * the card's number covers. No Android imports on purpose (JVM-tested).
 */
enum class SpendScope {
    /** The wallet (crypto) scope's fiat outflows. */
    WALLET,

    /** The card scope's outflows. */
    CARD,

    /** A bank account's payments (its credits are no refunds). */
    BANK,

    /** Every present scope combined. */
    BLENDED,
}

/**
 * Pure (JVM-tested) resolution of the parse-screen money-spent card.
 *
 * The card shows ONE number. When the model holds two or more of the
 * ledgers (wallet, card, bank account), every present one posts its number
 * and the scope chip ([chipVisible], [scopes]) toggles which one the card
 * covers. In a single-scope model nothing disambiguates: the chip stays
 * hidden and the card shows that ledger's number.
 *
 * [scope] is the EFFECTIVE scope after the stale-selection fallback below;
 * [text] is the number to render for it.
 */
data class SpendCard(
    val chipVisible: Boolean,
    val scope: SpendScope,
    val text: String?,
    /** The selectable scopes, in chip order (empty when the chip is hidden). */
    val scopes: List<SpendScope> = emptyList(),
) {
    companion object {
        /**
         * Resolves the posted scope texts for the chip's selection.
         *
         * @param walletText the wallet (crypto) scope number; null when the
         *   model has no crypto transactions
         * @param cardText the card scope number; null when the model has no
         *   card transactions (bank account rows are no card rows)
         * @param blendedText the combined number; non-null exactly when two
         *   or more scope numbers are present
         * @param requested the chip selection; null = no selection yet
         * @param bankText the bank accounts' number; null without one
         *
         * The default scope is the first present of wallet, card, bank - the
         * number the card has always shown. A selection whose scope has no
         * posted number (the chip state survives a model change) falls back
         * to that default, so the card always renders a number that exists.
         */
        fun resolve(
            walletText: String?,
            cardText: String?,
            blendedText: String?,
            requested: SpendScope?,
            bankText: String? = null,
        ): SpendCard {
            val present = listOfNotNull(
                SpendScope.WALLET.takeIf { walletText != null },
                SpendScope.CARD.takeIf { cardText != null },
                SpendScope.BANK.takeIf { bankText != null },
            )
            val mixed = present.size >= 2
            val fallback = present.firstOrNull() ?: SpendScope.WALLET
            val scope = requested ?: fallback
            val valid = if (scope == SpendScope.BLENDED) mixed else scope in present
            val effective = if (valid) scope else fallback
            val text = when (effective) {
                SpendScope.WALLET -> walletText
                SpendScope.CARD -> cardText
                SpendScope.BANK -> bankText
                SpendScope.BLENDED -> blendedText
            }
            return SpendCard(
                chipVisible = mixed,
                scope = effective,
                text = text,
                scopes = if (mixed) present + SpendScope.BLENDED else emptyList(),
            )
        }
    }
}
