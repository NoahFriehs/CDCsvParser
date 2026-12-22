package at.msd.friehs_bicha.cdcsvparser.core


/**
 * Typed per-wallet display state. A `null` field = the corresponding row
 * is hidden on the screen.
 *
 * The two sentinel strings carried by the fields are TRANSPORT TOKENS, not
 * user-facing literals: the screen maps them to localized resources
 * ([WalletAssets.NO_INTERNET] -> `Res.string.no_internet_connection`,
 * `"prices loading"` -> `Res.string.prices_loading`). The parse screen has
 * the same mapping; the wallet producers only ever emit [NO_INTERNET].
 */
data class WalletAssets(
    val moneySpent: String? = null,
    val assets: String? = null,
    val rewards: String? = null,
    val profitLoss: String? = null,
    /** The wallet is valued from cached prices of some age or the baseline table (offline); null = current. */
    val offlineNote: OfflinePriceNote? = null,
) {
    companion object {
        /** Prices not loaded yet (AssetValue not running) - transport token. */
        const val NO_INTERNET = "no internet connection"

        /** Connected, but the price provider is in its rate-limit cooldown - transport token. */
        const val PRICES_BUSY = "prices busy"

        /**
         * Card-wallet layout: card buckets are fiat-denominated, so only
         * "money spent" exists; the other three rows are hidden (null).
         */
        fun card(moneySpentText: String?): WalletAssets =
            WalletAssets(moneySpent = moneySpentText)

        /**
         * Standard-wallet layout: all four rows present. While the price
         * lookup is not running yet, the three derived values carry the
         * [NO_INTERNET] token (displayed as the localized "no internet
         * connection" text).
         */
        fun standard(
            moneySpentText: String,
            assetsText: String,
            rewardsText: String,
            profitLossText: String,
            pricesRunning: Boolean,
            offlineNote: OfflinePriceNote? = null,
        ): WalletAssets = if (pricesRunning) {
            WalletAssets(
                moneySpent = moneySpentText,
                assets = assetsText,
                rewards = rewardsText,
                profitLoss = profitLossText,
                offlineNote = offlineNote,
            )
        } else {
            WalletAssets(
                moneySpent = moneySpentText,
                assets = NO_INTERNET,
                rewards = NO_INTERNET,
                profitLoss = NO_INTERNET,
            )
        }
    }
}

/**
 * One wallet's posted entry, posted per wallet on [CoreService.assetMaps].
 */
data class AssetEntry(val walletId: Int, val assets: WalletAssets)

/**
 * Parse-screen card display state. A `null` field = row hidden; the derived
 * values carry the [WalletAssets.NO_INTERNET] / `"prices loading"`
 * transport tokens while prices are missing, mapped to localized
 * resources by the screen (same as the wallet screen).
 *
 * [attributionVisible]: `true` = show the price attribution footer (hidden
 * for files without crypto; the footer text is static in the screen).
 */
data class ParseData(
    val assets: String? = null,
    val moneySpent: String? = null,
    /**
     * Card scope's money spent (mixed wallet+card models only): null in
     * every single-scope model. In the card shape ([attributionVisible] =
     * false) [moneySpent] already IS the card-scope number, so these two
     * stay null there. Non-null exactly when the live model mixes both
     * scopes - the parse screen's scope chip is visible in that state.
     */
    val cardMoneySpent: String? = null,
    /** Both scopes' money spent summed; non-null under the same condition
     *  as [cardMoneySpent]. */
    val blendedMoneySpent: String? = null,
    val rewards: String? = null,
    val profitLoss: String? = null,
    /** The EUR cash on the exchange (formatted), shown under the asset value; null when none. */
    val cash: String? = null,
    /** Foreign cash without an FX rate yet, each in its own currency (formatted); empty = none. */
    val cashNoRate: List<String> = emptyList(),
    val attributionVisible: Boolean = true,
    val offlinePriceNote: OfflinePriceNote? = null,
    val parseBudgetNote: ParseBudgetNote? = null,
    /** Token wallets with a negative final balance (partial export), name +
     *  balance per wallet; EMPTY = no incomplete-history note row. Like the
     *  other notes this is a property of the LIVE model (recomputed on every
     *  post), not per-parse state. */
    val incompleteHistory: List<IncompleteWalletNote> = emptyList(),
    /** Held symbols without any price yet (valued at their baseline or 0); empty = no note. */
    val unpricedSymbols: List<String> = emptyList(),
    /** Held symbols valued at the baseline price because they get no live price (namesake tickers); empty = no note. */
    val baselineSymbols: List<String> = emptyList(),
    /** The wallet-scope money spent, EUR; null in the card shape. */
    val moneySpentEur: Double? = null,
    /** The value of the assets, EUR; null while the cards show a price placeholder. */
    val assetsEur: Double? = null,
    /** What the blended number adds to the wallet scope (card + bank money spent) of a mixed model, EUR; null otherwise. */
    val cardMoneySpentEur: Double? = null,
    /** The bank accounts' payments (outflow-signed like the card figure); null without a bank account. */
    val bankMoneySpent: String? = null,
    /** The bank accounts' balance; null without a bank account. */
    val bankBalance: String? = null,
    /** true = the balance derives from a balance the user entered, false = from the statement alone. */
    val bankAnchored: Boolean = false,
    /** Coin movements valued at the oldest known price (before the price history): invested and P/L are approximate. */
    val transferEstimated: Int = 0,
    /** Coin movements without any price, left out of invested and P/L (which are approximate then). */
    val transferUnpriced: Int = 0,
) {
    companion object {
        /**
         * Files without crypto transactions (card/fiat scope): only "money
         * spent" exists and the attribution footer is hidden.
         */
        fun card(moneySpentText: String?, parseBudgetNote: ParseBudgetNote? = null): ParseData =
            ParseData(
                moneySpent = moneySpentText,
                attributionVisible = false,
                parseBudgetNote = parseBudgetNote,
            )

        // Note: the card shape intentionally takes no incompleteHistory - a
        // card/fiat model holds only card wallets (never flagged), so the
        // note is empty by construction there.

        /**
         * Standard (crypto) files: footer stays up; the three derived
         * values follow the prices state (real values, the "prices
         * loading" token while the provider fetches, or the no-internet
         * token while it is not running).
         */
        fun standard(
            moneySpentText: String,
            assetsText: String,
            rewardsText: String,
            profitLossText: String,
            offlinePriceNote: OfflinePriceNote? = null,
            parseBudgetNote: ParseBudgetNote? = null,
            incompleteHistory: List<IncompleteWalletNote> = emptyList(),
            cardMoneySpent: String? = null,
            blendedMoneySpent: String? = null,
            cashText: String? = null,
            cashNoRate: List<String> = emptyList(),
            unpricedSymbols: List<String> = emptyList(),
            baselineSymbols: List<String> = emptyList(),
            moneySpentEur: Double? = null,
            assetsEur: Double? = null,
            cardMoneySpentEur: Double? = null,
            bankMoneySpent: String? = null,
            bankBalance: String? = null,
            bankAnchored: Boolean = false,
        ): ParseData = ParseData(
            moneySpent = moneySpentText,
            assets = assetsText,
            cash = cashText,
            cashNoRate = cashNoRate,
            rewards = rewardsText,
            profitLoss = profitLossText,
            cardMoneySpent = cardMoneySpent,
            blendedMoneySpent = blendedMoneySpent,
            offlinePriceNote = offlinePriceNote,
            parseBudgetNote = parseBudgetNote,
            incompleteHistory = incompleteHistory,
            unpricedSymbols = unpricedSymbols,
            baselineSymbols = baselineSymbols,
            moneySpentEur = moneySpentEur,
            assetsEur = assetsEur,
            cardMoneySpentEur = cardMoneySpentEur,
            bankMoneySpent = bankMoneySpent,
            bankBalance = bankBalance,
            bankAnchored = bankAnchored,
        )
    }
}

/** How the price-derived cards render. */
enum class PriceCardState { PRICED, LOADING, BUSY, OFFLINE }

/**
 * The price-derived cards' state (pure, JVM-tested). Any known price is
 * enough for real totals (the rest named in a note): blanking every card
 * for one never-priced symbol kept the screen in a placeholder, and each
 * re-post's refetch flipped it between loading and offline. With nothing
 * priced, offline is the connection flag the offline note also reads - a
 * rate-limit cooldown is not an outage.
 */
fun priceCardState(anyKnown: Boolean, connected: Boolean, rateLimited: Boolean): PriceCardState = when {
    anyKnown -> PriceCardState.PRICED
    !connected -> PriceCardState.OFFLINE
    rateLimited -> PriceCardState.BUSY
    else -> PriceCardState.LOADING
}

/**
 * The two-stage offline valuation note (transport for [ParseData]; the
 * screen renders the non-null parts as note row(s)). Present only while
 * [com.at.msd.friehs_bicha.cdcsvparser.price.AssetValue.isConnected] is
 * false AND degraded prices are actually in use (a cache entry of any
 * age and/or the static baseline table) - fresh-only valuations stay
 * note-free.
 */
data class OfflinePriceNote(
    /** Minutes since the oldest cache entry in use; null when no cache entry was used at all (everything from the static table). */
    val oldestAgeMinutes: Int? = null,
    /** At least one held symbol had no cache entry and was filled from the static baseline table. */
    val usesStaticBaseline: Boolean = false,
)

/**
 * One token wallet named by the incomplete-history note (transport for
 * [ParseData]): the wallet's display name + its negative final balance in
 * the wallet's own unit (number only - the screen renders
 * "name (balance)"). The check is on the ledger as posted, never on the
 * valuation.
 */
data class IncompleteWalletNote(
    val name: String,
    val balanceText: String,
)

/**
 * Partial-import note (transport for [ParseData]): the hard parse budget
 * cut the last import short. [unprocessedRows] &gt; 0 = the parser stopped
 * reading the input (that many lines were never read); 0 = every line was
 * read but the wallet aggregation stopped (the screen renders a distinct
 * wording for the two). [budgetSeconds] is the budget the cut hit - the
 * app passes its own constant into the core, so the note names the limit
 * that actually applied. Present only when the last import was cut: it is
 * per-parse process state (the core resets it at the start of every
 * parse), never part of the saved model.
 */
data class ParseBudgetNote(
    val unprocessedRows: Int,
    val budgetSeconds: Int,
)
