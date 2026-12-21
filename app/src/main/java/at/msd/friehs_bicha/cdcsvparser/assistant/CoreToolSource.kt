package at.msd.friehs_bicha.cdcsvparser.assistant

import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.FundSources
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.compose.fxRatesFor
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import kotlinx.datetime.yearMonth

/**
 * The tools' data from the live app: core queries on the cpp-core thread,
 * the posted wallets and transactions, the cached prices. Blocking - call on IO.
 */
class CoreToolSource : AssistantTools.ToolSource {

    override val today: LocalDate = LocalDate.now()

    override fun query(q: String): List<String> = CoreService.query(q)

    override fun netWorthLine(): String? = CoreService.netWorthSnapshot().firstOrNull { it.startsWith("NW;") }

    override fun wallets(): List<AssistantTools.WalletRow> {
        val wallets = Core.walletsFeed.value.orEmpty()
        val prices = HeldPrices.fromCache(wallets.map { it.currencyType })
        val names = Securities.fundNames(wallets)
        return wallets.map { w ->
            val amount = w.amount.toDouble()
            AssistantTools.WalletRow(
                symbol = w.currencyType,
                name = names[w.currencyType],
                amount = amount,
                valueEur = if (w.currencyType == "EUR") amount else prices[w.currencyType]?.let { it * amount },
                investedEur = w.moneySpent.toDouble(),
            )
        }
    }

    override fun transactions(): List<AssistantTools.TxRow> =
        Core.transactionsFeed.value.orEmpty().map { t ->
            AssistantTools.TxRow(
                id = t.transactionId,
                date = t.date?.date,
                type = t.transactionType?.name ?: "-",
                currency = t.currencyType,
                amount = t.amount.toDouble(),
                native = t.nativeAmount.toDouble(),
                description = t.description,
            )
        }

    private val spec: String by lazy {
        val needs = CoreService.query("TAXNEEDS")
        TaxLines.priceSpec(
            needs,
            fxRatesFor(needs),
            PriceHistoryPass.history.value.mapValues { it.value.points },
            manual = TaxPriceLine.manual(CoreService.sheetLines(TaxPriceLine.KIND)),
        )
    }

    override fun priceSpec(): String = spec

    override fun fundLines(): String = FundSources.fcLines(FundHoldings.cached().values)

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
