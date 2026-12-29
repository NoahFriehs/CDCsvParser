package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.BankSummary
import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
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
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.transactions.TransactionData
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.cashOnExchange
import at.msd.friehs_bicha.cdcsvparser.ui.display.incompleteHistoryNotes
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.wallet.WalletXmlSerializer
import at.msd.friehs_bicha.cdcsvparser.wallet.isRowOf
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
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

/**
 * Posts the core's state, feed by feed; every part reads the same settled
 * core. Runs on the cpp-core thread. The cards go out first, the wallets
 * once their transactions are attached.
 */
internal fun CoreService.provideDataToActivityFromCppCore() {
    calculateWalletBalances()

    // null = the core holds no model (nothing loaded or parsed yet): post
    // nothing, the screens keep their empty state instead of a 0 € model.
    val wallets = readWallets() ?: run {
        FileLog.w(TAG, "No core model to post (the wallet read returned null).")
        return
    }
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
    val open = wallets.filter { kotlin.math.abs(it.amount) > 1e-9 }.map { it.currencyType }.toSet()

    val totalMoneySpent = getTotalMoneySpent()
    val spend = readSpendFigures()
    // Set while the 5 s retry loop owns the recovery: the phase-2 fetch must not stack on top of it.
    var waitsForProvider = false
    val parseData = if (hasCryptoTx) {
        val cards = cryptoCards(wallets, currencies, open, cachePrices, totalMoneySpent, spend)
        waitsForProvider = cards.waitsForProvider
        cards.data
    } else {
        // Files without crypto (card / bank scope): only "money spent"
        // exists, the attribution footer is hidden (ParseData.card).
        ParseData.card(spend.cardText ?: spend.bankText, budgetNoteOfLastParse()).copy(
            cardMoneySpent = spend.cardText,
            bankMoneySpent = spend.bankText,
            bankBalance = spend.bankBalanceText,
            bankAnchored = spend.bank.anchored,
        )
    }
    parsedDataFeed.post(parseData)
    postChartRows(spend.hasBalance, spend.days)

    val transactionRows = getTransactionsAsString() ?: emptyArray<String>().also { nullRead("transactions") }
    val cardTransactionRows = getCardTransactionsAsStrings() ?: emptyArray<String>().also { nullRead("card transactions") }
    val transactions = readTransactions(transactionRows, isCard = false)
    transactionsFeed.post(transactions)
    val cardTransactions = readTransactions(cardTransactionRows, isCard = true)
    cardTransactionsFeed.post(cardTransactions)

    postWallets(wallets, transactions, cardTransactions, spend.bank)

    // The fast-start marker: there is a parsed state to start from.
    // An empty post (e.g. an empty parse result) never sets it.
    if (transactions.isNotEmpty() || cardTransactions.isNotEmpty()) {
        StartupPrefs.isAppModelSavedLocal = true
        FileLog.d(TAG, "Fast-start state marked")
    }

    // Price pass, phase 2: fetch what the cache is missing on the
    // price-check thread (network never on the cpp-core thread) and
    // re-run this function for the re-post. A warm pass fetches
    // nothing (no callback, no re-run).
    if (hasCryptoTx && !waitsForProvider) {
        // Securities are priced by the stock quotes below, never by the coin providers.
        priceProvider.fetchPricesBulkAsync(FiatCash.coinsOf(currencies)) {
            submitToCore { provideDataToActivityFromCppCore() }
        }
        fetchMissingSecurityQuotes(currencies.filter { Securities.isIsin(it) && it in open })
    }
}

/** The standard wallets with their final balances, the only core round trip for them per post; null = no model. */
private fun CoreService.readWallets(): ArrayList<Wallet>? {
    val rows = getWalletsAsString() ?: return null
    val swappedIn = CoreService.query("SWAPIN").associate { line ->
        val f = line.split(';')
        f[1].toInt() to f[2].toDouble()
    }
    return rows.mapTo(ArrayList()) {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        Wallet.fromData(data, swappedInEur = swappedIn[data.walletId] ?: 0.0)
    }
}

/**
 * Partial-import note: the per-parse cut state read on this thread after
 * the import. It survives the price re-posts of the SAME import and resets
 * with the next one (the core resets it at the start of every parse), so a
 * completed import posts no note.
 */
private fun budgetNoteOfLastParse(): ParseBudgetNote? = if (lastParseBudgetCut) {
    ParseBudgetNote(
        unprocessedRows = lastParseUnprocessedRows,
        budgetSeconds = (PARSE_BUDGET_MS / 1000).toInt(),
    )
} else null

/** The card and bank scopes' money spent; a null text = the model has no such scope, which hides its chip. */
private class SpendFigures(
    val bank: BankSummary,
    cardSpent: Double?,
    /** The `SPENDDAYS` lines the figures come from. */
    val days: List<String>,
) {
    val hasBank = bank.banks.isNotEmpty()
    /** Also the cash the user entered at a broker: it has a day series like an account. */
    val hasBalance = bank.accounts.isNotEmpty()
    val cardText = cardSpent?.let { StringHelper.formatAmountToString(it) }
    val bankText = if (hasBank) StringHelper.formatAmountToString(bank.spent) else null
    val bankBalanceText = if (hasBank) StringHelper.formatAmountToString(bank.banks.sumOf { it.balance }) else null
}

/**
 * Spend is a ledger fact - no price involved, so every price state carries
 * identical texts. A bank account's rows ride the card ledger but are no
 * card scope: the core reports them apart (their classified spend and the
 * account balance). The cards' figure is the rest of the Spending total: it
 * reads positive like there, also for Curve, which books payments positive
 * while every other card books them negative.
 */
private fun CoreService.readSpendFigures(): SpendFigures {
    val bank = BankSummary.parse(CoreService.query("BANK")) ?: BankSummary.EMPTY.also { nullRead("bank") }
    val hasCard = hasCardTx && (bank.banks.isEmpty() || bank.cardRows > 0)
    val days = if (hasCardTx) CoreService.query("SPENDDAYS") else emptyList()
    return SpendFigures(bank, if (hasCard) bank.cardSpent(SpendingLines.parseDays(days)) else null, days)
}

/** The crypto cards; [waitsForProvider] = they show a placeholder and the retry loop runs. */
private class CryptoCards(val data: ParseData, val waitsForProvider: Boolean)

private fun CoreService.cryptoCards(
    wallets: List<Wallet>,
    currencies: List<String>,
    open: Set<String>,
    cachePrices: Map<String, Double>,
    totalMoneySpent: Double,
    spend: SpendFigures,
): CryptoCards {
    // Which open coins are not valued at a current price; null = the screen
    // shows no note. Securities and cash have their own price sources.
    val offlinePriceNote = priceProvider.offlinePriceNote(
        currencies.filter { it in open && walletPartOf(it, false) == WalletPart.CRYPTO },
    )
    // Cash is a ledger fact (EUR at 1.0): every price state shows it.
    val cash = cashOnExchange(wallets)
    val cashText = cash.eur.takeIf { it >= 0.005 }?.let { StringHelper.formatAmountToString(it) }
    val cashNoRate = cash.unrated.map { (code, amount) -> StringHelper.formatAmountToString(amount, 2, code) }
    // A symbol is "known" when the cache holds ANY entry for it
    // (fresh, stale, or a 0.0 "no value" answer); EUR is pinned.
    // Stale beats "no internet": a previous provider failure never
    // blanks a cached model.
    val held = currencies.filter { it != "EUR" && it in open }
    val unanswered = held.filterNot { cachePrices.containsKey(it) }.distinct()
    // What the total leaves out: an answer of 0 is no price either.
    val unpriced = held.filterNot { UnpricedResidue.priced(cachePrices, it) }.distinct().sorted()
    // Held coins without a live price by design, valued at the baseline price.
    val baseline = held.filter { (cachePrices[it] ?: 0.0) > 0.0 && priceProvider.isBaselinePriced(it) }
        .distinct().sorted()
    val state = priceCardState(
        // A symbol the provider answered for without a price is settled
        // too: otherwise a ledger of only such coins waits forever.
        anyKnown = held.isEmpty() || unanswered.size < held.distinct().size ||
            unanswered.any { it in priceProvider.answeredWithoutPrice || FiatCash.isFiat(it) },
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
        // The phase-2 fetch is skipped then: this loop owns the recovery.
        startPriceRetryLoop(scope)
    }
    val amountOfAsset = if (placeholder == null) getValueOfAssets() else 0.0
    val data = ParseData.standard(
        moneySpentText = StringHelper.formatAmountToString(totalMoneySpent),
        assetsText = placeholder ?: StringHelper.formatAmountToString(amountOfAsset),
        rewardsText = placeholder ?: StringHelper.formatAmountToString(getTotalBonus()),
        profitLossText = placeholder ?: StringHelper.formatAmountToString(amountOfAsset - totalMoneySpent),
        offlinePriceNote = offlinePriceNote,
        parseBudgetNote = budgetNoteOfLastParse(),
        incompleteHistory = incompleteHistoryNotes(wallets),
        cardMoneySpent = spend.cardText,
        cashText = cashText,
        cashNoRate = cashNoRate,
        unpricedSymbols = if (placeholder == null) unpriced else emptyList(),
        baselineSymbols = if (placeholder == null) baseline else emptyList(),
        moneySpentEur = totalMoneySpent,
        assetsEur = if (placeholder == null) amountOfAsset else null,
        bankMoneySpent = spend.bankText,
        bankBalance = spend.bankBalanceText,
        bankAnchored = spend.bank.anchored,
    )
    return CryptoCards(data, waitsForProvider = state == PriceCardState.OFFLINE || state == PriceCardState.BUSY)
}

/**
 * The chart rows ride the SAME post as the cards: the parse screen observes
 * them instead of a one-shot side query, so a recreated screen can never
 * miss data the cards already got.
 */
private fun postChartRows(hasBalance: Boolean, spendingRows: List<String>) {
    val dailyRows: List<String> = getDailySeries()?.toList() ?: emptyList()
    val walletRows: List<String> = getDailyWalletSeries()?.toList() ?: emptyList()
    val uncostedRows: List<String> = getUncostedLegs()?.toList() ?: emptyList<String>().also { nullRead("uncosted legs") }
    FileLog.i(TAG, "chart series post: ${dailyRows.size} daily, ${walletRows.size} wallet rows, ${uncostedRows.size} uncosted legs")
    val bankRows = if (hasBalance) CoreService.query("BANKSERIES") else emptyList()
    chartSeriesFeed.post(ChartSeries(dailyRows, walletRows, uncostedRows, bankRows to CoreService.netWorthSnapshot(), spendingRows))
}

/** The core's row XML as transactions; a row that does not read is logged and left out. */
private fun readTransactions(rows: Array<String>, isCard: Boolean): ArrayList<Transaction> {
    val read = ArrayList<Transaction>()
    rows.forEach {
        val data = TransactionData()
        try {
            data.fromXml(it.replace("\n\t", ""))
            read.add(Transaction.fromData(data, isCard = isCard))
        } catch (e: Exception) {
            FileLog.e(TAG, "Exception: $e")
        }
    }
    RowKeys.posted.note(read)
    return read
}

/**
 * The cash the user entered at a broker, as a cash position beside the bank
 * accounts: what the net worth counts, Holdings list. The core knows no such
 * wallet, so the ids are below every one of its own. Each stands under the
 * depot's shown name ([names] = the `DEPOTNAMES` lines).
 */
internal fun depotCashWallets(bank: BankSummary, names: List<String>): List<Wallet> =
    bank.accounts.mapNotNull { a -> a.depot?.let { DepotCashLine.shownName(it, names) to a.balance } }.mapIndexed { i, (depot, eur) ->
        Wallet(
            walletId = DEPOT_CASH_FIRST_ID - i, currencyType = DepotCashLine.accountOf(depot), amount = eur, isCard = true,
            typeString = sourceText(depot) { blockingText(it) }, bankBalanceEur = eur,
        )
    }

private const val DEPOT_CASH_FIRST_ID = -1_000

/** Attaches the transactions to their wallets and posts every wallet feed. */
private fun CoreService.postWallets(
    wallets: ArrayList<Wallet>,
    transactions: List<Transaction>,
    cardTransactions: List<Transaction>,
    bank: BankSummary,
) {
    val cardRows = getCardWalletsAsStrings() ?: emptyArray<String>().also { nullRead("card wallets") }
    // The candidates by id and by coin: a scan of every wallet per row would grow with both.
    val byId = wallets.associateBy { it.walletId }
    val byCurrency = wallets.groupBy { it.currencyType }
    transactions.forEach { tx ->
        (listOfNotNull(byId[tx.walletId]) + byCurrency[tx.currencyType].orEmpty() + byCurrency[tx.toCurrency].orEmpty())
            .distinct().filter { isRowOf(tx, it) }.forEach { it.transactions.add(tx) }
    }
    val bankBalances = bank.accounts.associate { it.name to it.balance }
    val cardWallets = cardRows.mapTo(ArrayList()) {
        val data = WalletXmlSerializer().deserializeFromXml(it)
        Wallet.fromData(data, isCard = true, bankBalanceEur = bankBalances[data.currencyType])
    }
    cardTransactions.forEach { tx ->
        cardWallets.find { it.walletId == tx.walletId }?.transactions?.add(tx)
    }

    walletsFeed.post(wallets)
    outsideWalletsFeed.post(wallets.filterTo(ArrayList()) { it.isOutsideWallet })
    cardWalletsFeed.post(cardWallets)
    val all = ArrayList(wallets + cardWallets + depotCashWallets(bank, if (bank.accounts.size > bank.banks.size) CoreService.query("DEPOTNAMES") else emptyList()))
    allWalletsFeed.post(all)
    walletNames.post(Array(all.size) { all[it].typeString })
    // The core keeps no balance for an outside wallet: its figures would read as 0 €.
    assetMaps.post(
        wallets.mapTo(ArrayList()) {
            AssetEntry(it.walletId, if (it.isOutsideWallet) WalletAssets() else getAssetMap(it.walletId, it.currencyType))
        }.apply { cardWallets.forEach { add(AssetEntry(it.walletId, getCardAssetMap(it.walletId))) } },
    )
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
