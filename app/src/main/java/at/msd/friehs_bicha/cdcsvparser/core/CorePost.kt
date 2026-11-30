package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.allWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.assetMaps
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.cardTransactionsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.cardWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.chartSeriesFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.coreExecutor
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.getDailySeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.getDailyWalletSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCardTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCryptoTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.outsideWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.parsedDataFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.postedPriceGeneration
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.priceProvider
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.transactionsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletNames
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletsFeed
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.incompleteHistoryNotes
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletXmlSerializer
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


private const val TAG = "CoreService"

/**
 * Provides the data to the activity
 *
 * The C++ core is the only post path: with the native library loaded
 * the core's state is posted; without it there is no model to post -
 * the guarded refusal, the same surface as the parse guards.
 */
internal fun CoreService.provideDataToActivity() {
    if (isCoreInitialized) {
        provideDataToActivityFromCppCore()
    } else {
        FileLog.e(TAG, "The C++ core is unavailable; no model can be posted.")
        errorCounter.post((errorCounter.value ?: 0) + 1)
    }
}

@OptIn(DelicateCoroutinesApi::class)
internal fun CoreService.provideDataToActivityFromCppCore() {
    calculateWalletBalances()

    // Wallets up front (before the card post below): the
    // incomplete-history note needs them with FINAL balances, and
    // the feed posts further down reuse this very list
    // (transactions attach there), so this is the ONLY core round
    // trip for wallets per post.
    val wallets = getWalletsAsString()
    val wallets_ = ArrayList<Wallet>()
    wallets.forEach {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        wallets_.add(Wallet(data))
    }
    // Incomplete history: token wallets with a negative FINAL
    // balance - the partial-export signal (the early rows, e.g. the
    // first purchase, are missing). The detector excludes the
    // never-flagged families itself (card / fiat / outside);
    // empty list = the parse-screen note row stays off, which a
    // complete export always is for token wallets.
    val incompleteHistory = incompleteHistoryNotes(wallets_)

    val currencies = getCurrencies().toList()
    // Price pass, phase 1: a pure cache read - NO network on the
    // cpp-core thread (a cold 163-symbol cache used to block this
    // thread 10-70 s). The whole post below then renders in
    // milliseconds, priced from the cache (stale entries included,
    // by design); the phase-2 fetch at the end re-posts fresh values.
    // Read BEFORE the cache: a value landing in between makes the
    // next resume re-post once more instead of being missed.
    postedPriceGeneration = priceProvider.priceGeneration()
    // Every quote store (crypto + the stock holdings, which the core does
    // not save) pushes its cached quotes.
    val cachePrices = QuoteStores.pushAll(this)

    // Offline valuation note: while the connection flag says offline,
    // which era the numbers below carry - last cached prices (any age)
    // and/or the static baseline table. Online or fresh-only: the
    // helper returns null and the screen shows no note.
    val offlinePriceNote = priceProvider.offlinePriceNote(currencies)

    // Partial-import note: the per-parse cut state read on this thread
    // after the import. It survives the price re-posts of the SAME
    // import and resets with the next one (the core resets it at the
    // start of every parse), so a completed import posts no note.
    val parseBudgetNote = if (lastParseBudgetCut) {
        ParseBudgetNote(
            unprocessedRows = lastParseUnprocessedRows,
            budgetSeconds = (PARSE_BUDGET_MS / 1000).toInt(),
        )
    } else null

    var totalMoneySpent = getTotalMoneySpent()
    val totalMoneySpentString =
        StringHelper.formatAmountToString(totalMoneySpent)
    // Mixed model (both scopes live at once): the 2x2 money-spent
    // card disambiguates scope with a chip. The card-scope and the
    // combined (both-scopes) totals ride the SAME post as the wallet
    // scope; null in every single-scope model, which is what hides
    // the chip. Spend is a ledger fact - no price involved, so all
    // three price states below carry identical scope texts.
    val cardMoneySpentText: String?
    val blendedMoneySpentText: String?
    if (hasCryptoTx && hasCardTx) {
        val cardSpent = getTotalMoneySpentCard()
        cardMoneySpentText = StringHelper.formatAmountToString(cardSpent)
        blendedMoneySpentText =
            StringHelper.formatAmountToString(totalMoneySpent + cardSpent)
    } else {
        cardMoneySpentText = null
        blendedMoneySpentText = null
    }
    // Set in the offline branch below: there the 5 s retry loop owns
    // the recovery, so the phase-2 fetch must not stack on top of it.
    var offlinePlaceholder = false
    // Cash is a ledger fact (EUR at 1.0): every price state shows it.
    val cashText = cashOnExchange(wallets_).takeIf { it >= 0.005 }
        ?.let { StringHelper.formatAmountToString(it) }

    val parseData = if (hasCryptoTx) {
        // A symbol is "known" when the cache holds ANY entry for it
        // (fresh, stale, or a 0.0 "no value" answer); EUR is pinned.
        // Known prices mean the cards can show real numbers right now
        // (even a previous provider failure never blanks a cached
        // model - stale beats "no internet").
        val allPricesKnown =
            currencies.all { it == "EUR" || cachePrices.containsKey(it) }

        when {
            allPricesKnown -> {
                val amountOfAsset = getValueOfAssets()
                ParseData.standard(
                    moneySpentText = totalMoneySpentString,
                    assetsText = StringHelper.formatAmountToString(amountOfAsset),
                    rewardsText = StringHelper.formatAmountToString(getTotalBonus()),
                    profitLossText = StringHelper.formatAmountToString(
                        amountOfAsset - totalMoneySpent
                    ),
                    offlinePriceNote = offlinePriceNote,
                    parseBudgetNote = parseBudgetNote,
                    incompleteHistory = incompleteHistory,
                    cardMoneySpent = cardMoneySpentText,
                    blendedMoneySpent = blendedMoneySpentText,
                    cashText = cashText,
                )
            }

            AssetValue.getInstance().isRunning -> {
                // The provider is healthy but some prices are not
                // cached yet: transient placeholder; the phase-2
                // fetch re-posts the real values.
                FileLog.d(TAG, "Some prices are still loading; posting the placeholder.")
                ParseData.standard(
                    moneySpentText = totalMoneySpentString,
                    assetsText = "prices loading",
                    rewardsText = "prices loading",
                    profitLossText = "prices loading",
                    offlinePriceNote = offlinePriceNote,
                    parseBudgetNote = parseBudgetNote,
                    incompleteHistory = incompleteHistory,
                    cardMoneySpent = cardMoneySpentText,
                    blendedMoneySpent = blendedMoneySpentText,
                    cashText = cashText,
                )
            }

            else -> {
                offlinePlaceholder = true
                FileLog.e(TAG, "AssetValue is not running")
                AssetValue.getInstance().check()
                //check periodically if internet is back (on the cpp-core thread,
                //because provideDataToActivityFromCppCore touches JNI)
                scope.launch {
                    var checks = 0
                    while (!AssetValue.getInstance().isRunning) {
                        checks++
                        if (checks > 36) { // ~3 minutes: give up and keep the placeholder
                            FileLog.w(TAG, "Waiting for internet connection gave up.")
                            return@launch
                        }
                        FileLog.d(TAG, "Waiting for internet connection.")
                        delay(5000)
                        AssetValue.getInstance().check()
                    }
                    provideDataToActivityFromCppCore()
                }
                ParseData.standard(
                    moneySpentText = totalMoneySpentString,
                    assetsText = WalletAssets.NO_INTERNET,
                    rewardsText = WalletAssets.NO_INTERNET,
                    profitLossText = WalletAssets.NO_INTERNET,
                    offlinePriceNote = offlinePriceNote,
                    parseBudgetNote = parseBudgetNote,
                    incompleteHistory = incompleteHistory,
                    cardMoneySpent = cardMoneySpentText,
                    blendedMoneySpent = blendedMoneySpentText,
                    cashText = cashText,
                )
            }
        }
    } else {
        // Files without crypto (card/fiat scope): only "money spent"
        // exists, the attribution footer is hidden (ParseData.card).
        totalMoneySpent = getTotalMoneySpentCard()
        ParseData.card(StringHelper.formatAmountToString(totalMoneySpent), parseBudgetNote)
    }
    parsedDataFeed.post(parseData)

    // The chart rows ride the SAME post as the cards: the parse
    // screen observes them instead of a one-shot side query, so a
    // recreated fragment can never miss data the cards already got.
    // This function always runs on the cpp-core thread with the core
    // settled (parse completion, phase-2 price re-post, stale-price
    // refresh), so the rows are always fresh.
    val dailyRows: List<String> = getDailySeries()?.toList() ?: emptyList()
    val walletRows: List<String> = getDailyWalletSeries()?.toList() ?: emptyList()
    FileLog.i(TAG, "chart series post: ${dailyRows.size} daily, ${walletRows.size} wallet rows")
    chartSeriesFeed.post(ChartSeries(dailyRows, walletRows))

    //get transactions from core and post them
    val transactions = getTransactionsAsString()
    val cardTransactions = getCardTransactionsAsStrings()
    val transactions_ = ArrayList<Transaction>()
    val cardTransactions_ = ArrayList<CroCardTransaction>()
    transactions.forEach {
        val txData =
            TransactionData()
        val dataString = it.replace("\n\t", "")
        try {
            txData.fromXml(dataString)
            transactions_.add(Transaction(txData))
        } catch (e: Exception) {
            FileLog.e(TAG, "Exception: $e")
        }
    }
    transactionsFeed.post(transactions_)
    cardTransactions.forEach {
        val txData =
            TransactionData()
        val dataString = it.replace("\n\t", "")
        try {
            txData.fromXml(dataString)
            cardTransactions_.add(CroCardTransaction(txData))
        } catch (e: Exception) {
            FileLog.e(TAG, "Exception: $e")
        }
    }
    cardTransactionsFeed.post(cardTransactions_)


    // Standard wallets were fetched at the top of this function
    // (the note needs them before the card post); only the card
    // wallets come in here, and the transactions attach to the
    // SAME wallet objects as before.
    val cardWallets = getCardWalletsAsStrings()
    val cardWallets_ = ArrayList<Wallet>()
    transactions_.forEach { tx ->
        wallets_.find { it.walletId == tx.walletId }?.transactions?.add(tx)
    }
    cardWallets.forEach {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        cardWallets_.add(CroCardWallet(data))
    }
    cardTransactions_.forEach { tx ->
        cardWallets_.find { it.walletId == tx.walletId }?.transactions?.add(tx)
    }

    walletsFeed.post(wallets_)
    outsideWalletsFeed.post(wallets_.filter { it.isOutsideWallet } as ArrayList<Wallet>)
    cardWalletsFeed.post(cardWallets_)
    val allWalets = mutableListOf<Wallet>()
    allWalets.addAll(wallets_)
    allWalets.addAll(cardWallets_)
    allWalletsFeed.post(allWalets.toCollection(ArrayList()))

    val walletNames_ = Array<String?>(wallets_.size + cardWallets_.size) { _ -> null }
    val indexAll = wallets_.size
    wallets_.forEachIndexed { index, wallet ->
        walletNames_[index] = wallet.getTypeString()
    }
    cardWallets_.forEachIndexed { index, wallet ->
        walletNames_[index + indexAll] = wallet.getTypeString()
    }
    walletNames.post(walletNames_)
    val assetMaps_ = ArrayList<AssetEntry>()
    wallets_.forEach {
        assetMaps_.add(AssetEntry(it.walletId, getAssetMap(it.walletId)))
    }
    cardWallets_.forEach {
        assetMaps_.add(AssetEntry(it.walletId, getCardAssetMap(it.walletId)))
    }
    assetMaps.post(assetMaps_)

    // The fast-start marker: there is a parsed state to start from.
    // An empty post (e.g. an empty parse result) never sets it.
    if (transactions_.isNotEmpty() || cardTransactions_.isNotEmpty()) {
        PreferenceHelper.setIsAppModelSavedLocal(App.instance, true)
        FileLog.d(TAG, "Fast-start state marked")
    }

    // Price pass, phase 2: fetch what the cache is missing on the
    // price-check thread (network never on the cpp-core thread) and
    // re-run this function for the re-post. A warm pass fetches
    // nothing (no callback, no re-run); the offline branch keeps its
    // own 5 s retry loop and skips this.
    if (hasCryptoTx && !offlinePlaceholder) {
        priceProvider.fetchPricesBulkAsync(currencies) {
            coreExecutor.submit { provideDataToActivityFromCppCore() }
        }
    }
}

internal fun CoreService.getCardAssetMap(walletId: Int): WalletAssets {
    // Card buckets are fiat: the C++ path only carries "money
    // spent"; the other three rows are hidden (null) - the same shape
    // the old map posted (explicit nulls).
    return WalletAssets.card(StringHelper.formatAmountToString(getMoneySpentByWID(walletId)))
}

/**
 * Returns the amounts of the asset in the wallet
 *
 * @return the amount of the asset in the wallet
 */
internal fun CoreService.getAssetMap(walletId: Int): WalletAssets {
    val moneySpent = getMoneySpentByWID(walletId)
    return WalletAssets.standard(
        moneySpentText = StringHelper.formatAmountToString(moneySpent),
        assetsText = StringHelper.formatAmountToString(getValueOfAssetsByWID(walletId)),
        rewardsText = StringHelper.formatAmountToString(getTotalBonusByWID(walletId)),
        profitLossText = StringHelper.formatAmountToString(
            getValueOfAssetsByWID(walletId) - moneySpent
        ),
        // Cached prices of any age value the wallet; only a cold, failed
        // provider has nothing to show.
        pricesRunning = AssetValue.getInstance().let { it.isRunning || it.cacheKeys().isNotEmpty() },
    )
}
