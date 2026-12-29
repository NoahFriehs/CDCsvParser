package at.msd.friehs_bicha.cdcsvparser.assistant

import at.msd.friehs_bicha.cdcsvparser.app.GoalLine
import at.msd.friehs_bicha.cdcsvparser.app.GoalProgress
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.core.CoreSheet
import at.msd.friehs_bicha.cdcsvparser.core.netWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.missingTaxHistory
import at.msd.friehs_bicha.cdcsvparser.ui.nav.buildReturns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import at.msd.friehs_bicha.cdcsvparser.app.fxRatesFor
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.FundSources
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.rowValueEur
import kotlin.math.abs
import kotlin.math.withSign
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearMonth

/** A posted row as the model gets it. */
internal fun txRowOf(t: Transaction): AssistantTools.TxRow = AssistantTools.TxRow(
    id = t.transactionId,
    date = t.date?.date,
    type = when {
        t.isBank -> "bank"
        t.isCard -> "card"
        t.swappedFrom.isNotEmpty() -> "swap"
        else -> t.transactionType?.name ?: "-"
    },
    currency = t.currencyType,
    amount = t.shownAmount,
    native = rowValueEur(t),
    // Never the bank partner's name: a private payer is none of the model's business.
    description = t.description,
    toCurrency = t.toCurrency?.takeIf { !t.isCard && it.isNotEmpty() && t.toAmount != null },
    toAmount = t.toAmount?.takeIf { !t.isCard }?.let { abs(it).withSign(-t.amount) },
)

/** [wallets] as the model gets them, valued with [prices]; without a price there is no value, as beside the net worth. */
internal fun walletRowsOf(wallets: List<Wallet>, prices: Map<String, Double>, names: Map<String, String>): List<AssistantTools.WalletRow> =
    wallets.map { w ->
        AssistantTools.WalletRow(
            symbol = w.currencyType,
            name = names[w.currencyType],
            amount = w.amount,
            valueEur = when {
                w.currencyType == "EUR" -> w.amount
                UnpricedResidue.priced(prices, w.currencyType) -> prices.getValue(w.currencyType) * w.amount
                else -> null
            },
            investedEur = w.moneySpent,
        )
    }

/**
 * The tools' data from the live app: core queries on the cpp-core thread,
 * the posted wallets and transactions, the cached prices. Blocking - call on IO.
 */
class CoreToolSource : AssistantTools.ToolSource {

    override val today: LocalDate = LocalDate.now()

    override fun query(q: String): List<String> = CoreService.query(q)

    override fun netWorthLine(): String? = CoreService.netWorthSnapshot().firstOrNull { it.startsWith("NW;") }

    override fun wallets(): List<AssistantTools.WalletRow> {
        val wallets = Core.heldWallets
        val prices = HeldPrices.fromCache(wallets.map { it.currencyType })
        return walletRowsOf(wallets, prices, Securities.fundNames(wallets))
    }

    override fun transactions(): List<AssistantTools.TxRow> =
        (Core.transactionsFeed.value.orEmpty() + Core.cardTransactionsFeed.value.orEmpty()).map(::txRowOf)

    private val spec: String by lazy {
        val needs = CoreService.query("TAXNEEDS")
        awaitTaxHistory(needs)
        TaxLines.priceSpec(
            needs,
            fxRatesFor(needs),
            PriceHistoryPass.history.value.mapValues { it.value.points },
            manual = TaxPriceLine.manual(CoreService.sheetLines(TaxPriceLine.KIND)),
        )
    }

    override fun priceSpec(): String = spec

    /**
     * Without the older closes a transfer-in counts at 0 and the tax comes out
     * too high: asks for them like the Tax screen and waits a while. What is
     * still missing then goes out as a NOPRICE warning.
     */
    private fun awaitTaxHistory(needs: List<String>) {
        fun complete(history: Map<String, DailyPrices>) = missingTaxHistory(needs, history.mapValues { it.value.points }).isEmpty()
        val now = PriceHistoryPass.history.value
        if (complete(now)) return
        missingTaxHistory(needs, now.mapValues { it.value.points }).forEach { (coin, days) -> PriceHistoryPass.ensureAlso(coin, days) }
        runBlocking { withTimeoutOrNull(HISTORY_WAIT_MS) { snapshotFlow { PriceHistoryPass.history.value }.first(::complete) } }
    }

    /** Priced once per question: returns and FIRE stand on the same series. */
    private val build by lazy {
        runBlocking { buildReturns(Core.chartSeriesFeed.value, PriceHistoryPass.history.value, "", CoreSheet, Dispatchers.IO) }
    }

    override fun returns(): AssistantTools.ReturnsRow? = build.state?.let {
        AssistantTools.ReturnsRow(
            it.firstDay, it.metrics.twrAbsolute, it.metrics.twrAnnualized, it.metrics.mwrAbsolute, it.metrics.mwrAnnualized,
            laterThanFirstBuy = it.estimatedBefore,
        )
    }

    override fun goals(): List<AssistantTools.GoalRow> {
        val progress = CoreService.netWorthSnapshot().mapNotNull(GoalProgress::parse).associateBy { it.id }
        return CoreService.sheetLines(GoalLine.KIND).mapNotNull(GoalLine::parse).mapNotNull { goal ->
            progress[goal.id]?.let { AssistantTools.GoalRow(goal.label, goal.metric.token, it.currentEur, goal.targetEur, goal.targetDate) }
        }
    }

    override fun fire(): List<String> = CoreSheet.fire(build.pricedLines)

    override fun fundLines(): String = FundSources.fcLines(FundHoldings.cached().values)

    private companion object {
        const val HISTORY_WAIT_MS = 15_000L
    }

    /**
     * The fixed summary for a model without tool calling: net worth,
     * holdings, last month's wrap-up and the income totals.
     */
    fun context(): String {
        val lastMonth = today.yearMonth.minusMonths(1)
        return listOf("net_worth" to "{}", "holdings" to "{}", "monthly_wrapup" to """{"month":"$lastMonth"}""", "income" to "{}")
            .joinToString("\n\n") { (name, args) ->
                val out = AssistantTools.run(name, args, this)
                "## ${out.label}\n${out.content}"
            }
    }
}
