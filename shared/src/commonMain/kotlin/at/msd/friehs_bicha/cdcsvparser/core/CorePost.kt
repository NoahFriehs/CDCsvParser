package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.PARSE_BUDGET_MS
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.allWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.assetMaps
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.cardTransactionsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.cardWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.chartSeriesFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.errorCounter
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.getDailySeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.getDailyWalletSeries
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.getUncostedLegs
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCardTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.hasCryptoTx
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseBudgetCut
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.lastParseUnprocessedRows
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.outsideWalletsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.parsedDataFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.postedPriceGeneration
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.postedQuotesGeneration
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.priceProvider
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.submitToCore
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.transactionsFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletNames
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.walletsFeed
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.incompleteHistoryNotes
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletXmlSerializer
import at.msd.friehs_bicha.cdcsvparser.wallet.isRowOf
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


private const val TAG = "CoreService"

// A null read is a core failure, not an empty model: the log tells them apart.
private fun nullRead(what: String) = FileLog.w(TAG, "The core's $what read returned null; posting none.")

/**
 * Provides the data to the activity
 *
 * The C++ core is the only post path: with the native library loaded
 * the core's state is posted; without it there is no model to post -
 * the guarded refusal, the same surface as the parse guards.
 */
fun CoreService.provideDataToActivity() {
    if (holdsPost()) return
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
    // null = the core holds no model (nothing loaded or parsed yet): post
    // nothing, the screens keep their empty state instead of a 0 € model.
    val wallets = getWalletsAsString() ?: run {
        FileLog.w(TAG, "No core model to post (the wallet read returned null).")
        return
    }
    val swappedIn = CoreService.query("SWAPIN").associate { line ->
        val f = line.split(';')
        f[1].toInt() to f[2].toDouble()
    }
    val wallets_ = ArrayList<Wallet>()
    wallets.forEach {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        wallets_.add(Wallet.fromData(data, swappedInEur = swappedIn[data.walletId] ?: 0.0))
    }
    // Incomplete history: token wallets with a negative FINAL
    // balance - the partial-export signal (the early rows, e.g. the
    // first purchase, are missing). The detector excludes the
    // never-flagged families itself (card / fiat / outside);
    // empty list = the parse-screen note row stays off, which a
    // complete export always is for token wallets.
    val incompleteHistory = incompleteHistoryNotes(wallets_)

    val currencies = getCurrencies()?.toList() ?: emptyList<String>().also { nullRead("currencies") }
    // Price pass, phase 1: a pure cache read - NO network on the
    // cpp-core thread (a cold 163-symbol cache used to block this
    // thread 10-70 s). The whole post below then renders in
    // milliseconds, priced from the cache (stale entries included,
    // by design); the phase-2 fetch at the end re-posts fresh values.
    // Read BEFORE the cache: a value landing in between makes the
    // next resume re-post once more instead of being missed.
    postedPriceGeneration = priceProvider.priceGeneration()
    postedQuotesGeneration = StockPriceStore.contentGeneration
    // Every quote store (crypto + the stock holdings, which the core does
    // not save) pushes its cached quotes.
    val cachePrices = QuoteStores.pushAll(this)

    // A closed position is worth 0 at any price: it needs none. A sale of
    // the whole position can leave a float residue, hence the tolerance.
    val open = wallets_.filter { kotlin.math.abs(it.amount) > 1e-9 }.map { it.currencyType }.toSet()

    // Which open coins are not valued at a current price; null = the screen
    // shows no note. Securities and cash have their own price sources.
    val offlinePriceNote = priceProvider.offlinePriceNote(
        currencies.filter { it in open && walletPartOf(it, false) == WalletPart.CRYPTO },
    )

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
    // card disambiguates scope with a chip. The card-scope and
    // bank totals ride the SAME post as the wallet
    // scope; null in every single-scope model, which is what hides
    // the chip. Spend is a ledger fact - no price involved, so all
    // three price states below carry identical scope texts.
    // A bank account's rows ride the card ledger but are no card scope:
    // the core reports them apart (their classified spend, outflow-signed like the
    // card figure, and the account balance).
    val bank = if (hasCardTx) {
        BankSummary.parse(CoreService.query("BANK")) ?: BankSummary.EMPTY.also { nullRead("bank") }
    } else BankSummary.EMPTY
    val hasBank = bank.accounts.isNotEmpty()
    val hasCard = hasCardTx && (!hasBank || bank.cardRows > 0)
    val cardSpent = if (hasCard) getTotalMoneySpentCard() else null
    val bankSpent = if (hasBank) -bank.spent else null
    val cardMoneySpentText = cardSpent?.let { StringHelper.formatAmountToString(it) }
    val bankMoneySpentText = bankSpent?.let { StringHelper.formatAmountToString(it) }
    val bankBalanceText = if (hasBank) StringHelper.formatAmountToString(bank.balance) else null
    // Set in the offline branch below: there the 5 s retry loop owns
    // the recovery, so the phase-2 fetch must not stack on top of it.
    var offlinePlaceholder = false
    // Cash is a ledger fact (EUR at 1.0): every price state shows it.
    val cash = cashOnExchange(wallets_)
    val cashText = cash.eur.takeIf { it >= 0.005 }?.let { StringHelper.formatAmountToString(it) }
    val cashNoRate = cash.unrated.map { (code, amount) -> StringHelper.formatAmountToString(amount, 2, code) }

    val parseData = if (hasCryptoTx) {
        // A symbol is "known" when the cache holds ANY entry for it
        // (fresh, stale, or a 0.0 "no value" answer); EUR is pinned.
        // Stale beats "no internet": a previous provider failure never
        // blanks a cached model.
        val held = currencies.filter { it != "EUR" && it in open }
        val unpriced = held.filterNot { cachePrices.containsKey(it) }.distinct().sorted()
        // Held coins without a live price by design, valued at the baseline price.
        val baseline = held.filter { (cachePrices[it] ?: 0.0) > 0.0 && priceProvider.isBaselinePriced(it) }
            .distinct().sorted()
        val state = priceCardState(
            // A symbol the provider answered for without a price is settled
            // too: otherwise a ledger of only such coins waits forever.
            anyKnown = held.isEmpty() || unpriced.size < held.distinct().size ||
                unpriced.any { it in priceProvider.answeredWithoutPrice },
            connected = priceProvider.isConnected,
            rateLimited = priceProvider.isRateLimited(),
        )
        val placeholder = when (state) {
            PriceCardState.PRICED -> null
            PriceCardState.LOADING -> "prices loading"
            PriceCardState.BUSY -> WalletAssets.PRICES_BUSY
            PriceCardState.OFFLINE -> WalletAssets.NO_INTERNET
        }
        if (state == PriceCardState.OFFLINE || state == PriceCardState.BUSY) {
            // The phase-2 fetch is skipped below: this loop owns the recovery.
            offlinePlaceholder = true
            startPriceRetryLoop(scope)
        }
        val amountOfAsset = if (placeholder == null) getValueOfAssets() else 0.0
        ParseData.standard(
            moneySpentText = totalMoneySpentString,
            assetsText = placeholder ?: StringHelper.formatAmountToString(amountOfAsset),
            rewardsText = placeholder ?: StringHelper.formatAmountToString(getTotalBonus()),
            profitLossText = placeholder ?: StringHelper.formatAmountToString(amountOfAsset - totalMoneySpent),
            offlinePriceNote = offlinePriceNote,
            parseBudgetNote = parseBudgetNote,
            incompleteHistory = incompleteHistory,
            cardMoneySpent = cardMoneySpentText,
            cashText = cashText,
            cashNoRate = cashNoRate,
            unpricedSymbols = if (placeholder == null) unpriced else emptyList(),
            baselineSymbols = if (placeholder == null) baseline else emptyList(),
            moneySpentEur = totalMoneySpent,
            assetsEur = if (placeholder == null) amountOfAsset else null,
            bankMoneySpent = bankMoneySpentText,
            bankBalance = bankBalanceText,
            bankAnchored = bank.anchored,
        )
    } else {
        // Files without crypto (card / bank scope): only "money spent"
        // exists, the attribution footer is hidden (ParseData.card).
        totalMoneySpent = cardSpent ?: 0.0
        ParseData.card(cardMoneySpentText ?: bankMoneySpentText, parseBudgetNote).copy(
            cardMoneySpent = cardMoneySpentText,
            bankMoneySpent = bankMoneySpentText,
            bankBalance = bankBalanceText,
            bankAnchored = bank.anchored,
        )
    }
    parsedDataFeed.post(parseData)

    // The chart rows ride the SAME post as the cards: the parse
    // screen observes them instead of a one-shot side query, so a
    // recreated screen can never miss data the cards already got.
    // This function always runs on the cpp-core thread with the core
    // settled (parse completion, phase-2 price re-post, stale-price
    // refresh), so the rows are always fresh.
    val dailyRows: List<String> = getDailySeries()?.toList() ?: emptyList()
    val walletRows: List<String> = getDailyWalletSeries()?.toList() ?: emptyList()
    val uncostedRows: List<String> = getUncostedLegs()?.toList() ?: emptyList<String>().also { nullRead("uncosted legs") }
    FileLog.i(TAG, "chart series post: ${dailyRows.size} daily, ${walletRows.size} wallet rows, ${uncostedRows.size} uncosted legs")
    val bankRows = if (hasBank) CoreService.query("BANKSERIES") else emptyList()
    val spendingRows = if (hasCardTx) CoreService.query("SPENDDAYS") else emptyList()
    chartSeriesFeed.post(ChartSeries(dailyRows, walletRows, uncostedRows, bankRows to CoreService.netWorthSnapshot(), spendingRows))

    //get transactions from core and post them
    val transactions = getTransactionsAsString() ?: emptyArray<String>().also { nullRead("transactions") }
    val cardTransactions = getCardTransactionsAsStrings() ?: emptyArray<String>().also { nullRead("card transactions") }
    val transactions_ = ArrayList<Transaction>()
    val cardTransactions_ = ArrayList<Transaction>()
    transactions.forEach {
        val txData =
            TransactionData()
        val dataString = it.replace("\n\t", "")
        try {
            txData.fromXml(dataString)
            transactions_.add(Transaction.fromData(txData))
        } catch (e: Exception) {
            FileLog.e(TAG, "Exception: $e")
        }
    }
    RowKeys.posted.note(transactions_)
    transactionsFeed.post(transactions_)
    cardTransactions.forEach {
        val txData =
            TransactionData()
        val dataString = it.replace("\n\t", "")
        try {
            txData.fromXml(dataString)
            cardTransactions_.add(Transaction.fromData(txData, isCard = true))
        } catch (e: Exception) {
            FileLog.e(TAG, "Exception: $e")
        }
    }
    RowKeys.posted.note(cardTransactions_)
    cardTransactionsFeed.post(cardTransactions_)


    // Standard wallets were fetched at the top of this function
    // (the note needs them before the card post); only the card
    // wallets come in here, and the transactions attach to the
    // SAME wallet objects as before.
    val cardWallets = getCardWalletsAsStrings() ?: emptyArray<String>().also { nullRead("card wallets") }
    val cardWallets_ = ArrayList<Wallet>()
    // The candidates by id and by coin: a scan of every wallet per row would grow with both.
    val byId = wallets_.associateBy { it.walletId }
    val byCurrency = wallets_.groupBy { it.currencyType }
    transactions_.forEach { tx ->
        (listOfNotNull(byId[tx.walletId]) + byCurrency[tx.currencyType].orEmpty() + byCurrency[tx.toCurrency].orEmpty())
            .distinct().filter { isRowOf(tx, it) }.forEach { it.transactions.add(tx) }
    }
    cardWallets.forEach {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        cardWallets_.add(Wallet.fromData(data, isCard = true))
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
        walletNames_[index] = wallet.typeString
    }
    cardWallets_.forEachIndexed { index, wallet ->
        walletNames_[index + indexAll] = wallet.typeString
    }
    walletNames.post(walletNames_)
    val assetMaps_ = ArrayList<AssetEntry>()
    wallets_.forEach {
        // The core keeps no balance for an outside wallet: its figures would read as 0 €.
        assetMaps_.add(AssetEntry(it.walletId, if (it.isOutsideWallet) WalletAssets() else getAssetMap(it.walletId, it.currencyType)))
    }
    cardWallets_.forEach {
        assetMaps_.add(AssetEntry(it.walletId, getCardAssetMap(it.walletId)))
    }
    assetMaps.post(assetMaps_)

    // The fast-start marker: there is a parsed state to start from.
    // An empty post (e.g. an empty parse result) never sets it.
    if (transactions_.isNotEmpty() || cardTransactions_.isNotEmpty()) {
        StartupPrefs.isAppModelSavedLocal = true
        FileLog.d(TAG, "Fast-start state marked")
    }

    // Price pass, phase 2: fetch what the cache is missing on the
    // price-check thread (network never on the cpp-core thread) and
    // re-run this function for the re-post. A warm pass fetches
    // nothing (no callback, no re-run); the offline branch keeps its
    // own 5 s retry loop and skips this.
    if (hasCryptoTx && !offlinePlaceholder) {
        // Securities are priced by the stock quotes below, never by the coin providers.
        priceProvider.fetchPricesBulkAsync(currencies.filterNot(Securities::isIsin)) {
            submitToCore { provideDataToActivityFromCppCore() }
        }
        fetchMissingSecurityQuotes(currencies.filter { Securities.isIsin(it) && it in open })
    }
}

private val securityQuotesInFlight = atomic(false)
private val securityQuoteTriedAt = ConcurrentMap<String, Long>()
private const val SECURITY_QUOTE_RETRY_MS = 15 * 60_000L

/**
 * Held securities without a stock quote yet (a fresh import): fetch them
 * off the core thread and re-post once they are in. The quotes are checked
 * again afterwards rather than trusting the refresh's answer - the history
 * pass may have fetched them a moment earlier, which leaves this refresh
 * with nothing new.
 */
private fun CoreService.fetchMissingSecurityQuotes(isins: List<String>) {
    val now = nowMs()
    // An ISIN no source lists keeps no quote: without a floor every post
    // would search for it again.
    val missing = isins.filterNot(StockPriceStore.currentPrices()::containsKey)
        .filter { now - (securityQuoteTriedAt[it] ?: 0L) >= SECURITY_QUOTE_RETRY_MS }
    if (missing.isEmpty() || !securityQuotesInFlight.compareAndSet(false, true)) return
    missing.forEach { securityQuoteTriedAt[it] = now }
    securityQuoteJobs.launch {
        runCatching { StockPriceStore.refreshSync(missing) }
            .onFailure { FileLog.e(TAG, "Security quotes failed: $it") }
        securityQuotesInFlight.value = false
        if (missing.any(StockPriceStore.currentPrices()::containsKey)) {
            submitToCore {
                provideDataToActivityFromCppCore()
                StockPriceStore.publish()
            }
        }
    }
}

private val securityQuoteJobs = coreScope(Dispatchers.IO) { e ->
    FileLog.e(TAG, "Security quotes failed: ${e::class.qualifiedName}: ${e.message}")
}

internal fun CoreService.getCardAssetMap(walletId: Int): WalletAssets {
    // Card buckets are fiat: the C++ path only carries "money
    // spent"; the other three rows are hidden (null).
    return WalletAssets.card(StringHelper.formatAmountToString(getMoneySpentByWID(walletId)))
}

/**
 * Returns the amounts of the asset in the wallet
 *
 * @return the amount of the asset in the wallet
 */
internal fun CoreService.getAssetMap(walletId: Int, currency: String): WalletAssets {
    val moneySpent = getMoneySpentByWID(walletId)
    // A coin valued from an old cache entry or the baseline table says so,
    // like the Overview (securities and cash have their own price sources).
    val offlineNote = if (walletPartOf(currency, false) == WalletPart.CRYPTO) {
        AssetValue.getInstance().offlinePriceNote(listOf(currency))
    } else {
        null
    }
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
        offlineNote = offlineNote,
    )
}

// One recovery loop at a time: every post in the offline / cooldown state
// used to start its own, and the stacked loops kept re-posting.
@Volatile
private var priceRetryActive = false

/** Probes the provider every 5 s (about 3 minutes at most) and re-posts once it answers. */
private fun CoreService.startPriceRetryLoop(scope: CoroutineScope) {
    if (priceRetryActive) return
    priceRetryActive = true
    priceProvider.check()
    scope.launch {
        try {
            var checks = 0
            // A cooldown ends by itself, so it does not count as a failed check;
            // re-posting inside it would only start the next loop at once.
            while (!priceProvider.isRunning || !priceProvider.isConnected || priceProvider.isRateLimited()) {
                if (!priceProvider.isRateLimited()) checks++
                if (checks > 36) {
                    FileLog.w(TAG, "Waiting for the price provider gave up.")
                    return@launch
                }
                FileLog.d(TAG, "Waiting for the price provider.")
                delay(5000)
                if (!priceProvider.isRateLimited()) priceProvider.check()
            }
        } finally {
            priceRetryActive = false
        }
        provideDataToActivityFromCppCore()
    }
}
