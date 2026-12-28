package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.BankBalanceLine
import at.msd.friehs_bicha.cdcsvparser.app.ClassFlow
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.DepotFlow
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.IncomeLines
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_signup_pw_to_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_savings_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.money_spent_label
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.AllocationDonut
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.DepotList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.DepotScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.DepotScopeChips
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.LookThroughContent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.LookThroughState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuide
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuideList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.ClassFlowBody
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.FireScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.NetWorthBridgeCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.NetWorthOriginCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.ProjectionCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.HeroCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.MetricCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.MovementsList
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.AboutScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.AssistantContent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.LoginScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.MoreScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.SignUpScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.DepotFlowBody
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.FlowBarsChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.FlowPeriod
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.FlowsContent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.FoundAccounts
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.HistoryCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.IncomeContent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.SuggestedAccounts
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.E1kvSection
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPosition
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import com.android.tools.screenshot.PreviewTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.stringResource

/** Every screenshot in both themes, at the local AVD's phone width. */
// Locale and font scale pinned: the references must not follow the recording host.
@Preview(name = "light", widthDp = 411, showBackground = true, locale = "en", fontScale = 1f)
@Preview(name = "dark", widthDp = 411, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "en", fontScale = 1f)
annotation class LightDark

@Composable
private fun Themed(content: @Composable () -> Unit) {
    CdcsvTheme {
        Surface(color = MaterialTheme.colorScheme.background) { content() }
    }
}

@PreviewTest
@LightDark
@Composable
fun LoginScreenPreview() = Themed {
    LoginScreen(
        onLogin = { _, _ -> },
        onSkipLogin = {},
        onSignup = {},
        onForgotPassword = {},
        errorMessage = null,
    )
}

@PreviewTest
@LightDark
@Composable
fun SignUpScreenErrorPreview() = Themed {
    SignUpScreen(onSignup = { _, _ -> }, errorMessage = stringResource(Res.string.error_signup_pw_to_short))
}

@PreviewTest
@LightDark
@Composable
fun MoreScreenPreview() = Themed {
    MoreScreen(
        isSignedIn = false,
        onNetWorthClick = {},
        onHistoryClick = {},
        onLoadFromDbClick = {},
        onManualClick = {},
        onSpendingClick = {},
        onWrapUpClick = {},
        onTaxClick = {},
        onIncomeClick = {},
        onFlowsClick = {},
        onAssistantClick = {},
        onSettingsClick = {},
        onAboutClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun HeroCardGainPreview() = Themed {
    HeroCard(
        summary = SummaryDelta(
            headlineEur = 12345.67,
            isNetWorth = true,
            deltaEur = 210.5,
            deltaPercent = 1.73,
            basis = DeltaBasis.DAY,
        ),
        onClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun HeroCardLossWithoutComparisonPreview() = Themed {
    HeroCard(
        summary = SummaryDelta(
            headlineEur = -865.95,
            isNetWorth = false,
            deltaEur = null,
            deltaPercent = null,
            basis = DeltaBasis.DAY,
        ),
        onClick = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun MetricCardPreview() = Themed {
    MetricCard(
        iconRes = Res.drawable.ic_savings_24,
        tint = MaterialTheme.colorScheme.primary,
        label = stringResource(Res.string.money_spent_label),
        value = "1.234,56 €",
        subline = "+ 120 € cash",
    )
}

@PreviewTest
@LightDark
@Composable
fun AboutScreenPreview() = Themed {
    AboutScreen(onMailClick = {})
}

@PreviewTest
@LightDark
@Composable
fun ExportGuideListPreview() = Themed {
    ExportGuideList(onOpen = {})
}

@PreviewTest
@LightDark
@Composable
fun ExportGuidePreview() = Themed {
    ExportGuide(ExportSource.TrCsv, onBack = {})
}

@PreviewTest
@LightDark
@Composable
fun E1kvSectionPreview() = Themed {
    E1kvSection(
        year = 2025,
        data = at.msd.friehs_bicha.cdcsvparser.app.E1kvLines.parse(
            listOf(
                "KZ;2025;994;28.60;SSELL:2025",
                "KZ;2025;898;12.50;DIV:2025",
                "KZ;2025;861;2.00;INT:2025",
                "KN;2025;CRYPTO_INCOME;-",
                "KN;2025;FOREIGN_WHT;-",
            ),
        )[2025],
        foreignTaxEur = null,
        onOpen = { _, _ -> null },
        onEditForeignTax = {},
        onExportPdf = {},
        onExportCsv = {},
        onCopied = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun IncomeContentPreview() = Themed {
    IncomeContent(
        data = at.msd.friehs_bicha.cdcsvparser.app.IncomeLines.parse(
            listOf(
                "IM;2025-09;5;1.38;3.62",
                "IM;2025-12;7;1.88;5.12",
                "IM;2026-03;5;1.38;3.62",
                "IS;IE00B3XXRP09;15;15;3;QUARTERLY;2026-03-15;20",
                "IS;CASH;2;2;1;IRREGULAR;2025-12-01;2",
                "IT;17;12.36;22",
                "IX;2026-09-15;IE00B3XXRP09;6.67",
                "IX;2026-12-01;CASH;2",
            ),
        ),
        names = mapOf("IE00B3XXRP09" to "Vanguard FTSE All-World UCITS ETF"),
        current = YearMonth(2026, 4),
        onOpenRows = { _, _ -> },
    )
}

/** Inside a scrolling page, as the screen hosts it: a scroll of its own would crash. */
@PreviewTest
@LightDark
@Composable
fun IncomeEmptyPreview() = Themed {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        IncomeContent(IncomeLines.parse(emptyList()), emptyMap(), YearMonth(2026, 4), onOpenRows = { _, _ -> })
    }
}

/** As [IncomeEmptyPreview], for the flows. */
@PreviewTest
@LightDark
@Composable
fun FlowsEmptyPreview() = Themed {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        FlowsContent(FlowLines.parse(emptyList()), LocalDate(2026, 4, 1), onImport = {}, onChanged = {})
    }
}

/** What the money paid in at one exchange did there: bought, sold, and some left. */
@PreviewTest
@LightDark
@Composable
fun DepotFlowPreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        val labels = DepotFlow.Labels("Kraken", "Paid in", "Paid out", "Sales", "Cash from earlier", "Not assigned", "Cash", "Tax withheld", { it }, { "Other ($it)" })
        val trades = DepotFlow.parse(listOf("FB;BTC;3500;0;40;0", "FB;ETH;600;355;9;1", "FB;ADA;40;0;1;0", "FB;SOL;30;0;1;0", "FB;-;2"))
        val cash = DepotCashLine(BankBalanceLine("bk-1", "depot:kraken", LocalDate(2026, 4, 30), 372.0), 372.0, counted = true)
        DepotFlowBody("Kraken", DepotFlow.build(4_500.0, trades.list, labels, cash.thenEur), trades.unrated, cash)
    }
}

/** The opened crypto class: two exchanges and a wallet, one coin below zero at another place. */
@PreviewTest
@LightDark
@Composable
fun ClassFlowPreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        fun held(currency: String, eur: Double) = DepotPosition(1, currency, currency, if (eur < 0) -1.0 else 1.0, eur)
        val places = listOf(
            DepotRow("Kraken", listOf(held("BTC", 3_200.0), held("ETH", 900.0), held("SOL", 400.0))),
            DepotRow("Ledger", listOf(held("BTC", 1_500.0), held("ETH", -250.0))),
            DepotRow("Bitpanda", listOf(held("ADA", 60.0), held("DOT", 40.0))),
        )
        val labels = ClassFlow.Labels("Crypto", "Missing", "Overdrawn", { it.depot }, { "Other ($it)" })
        ClassFlowBody("Crypto", ClassFlow.build(SankeyKind.CRYPTO, places, labels))
    }
}

/** Where the net worth came from: a loan and a price gain, nothing tapped. */
@PreviewTest
@LightDark
@Composable
fun NetWorthOriginPreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        val figures = NetWorthOrigin.Figures(
            portfolioEur = 21_500.0, putIn = NetWorthOrigin.Split(6_000.0, 9_000.0, 900.0), rewards = NetWorthOrigin.Split(700.0, 0.0, 6.0),
            incomeEur = 250.0, unknownEur = 0.0, cryptoEur = 9_400.0, securitiesEur = 11_200.0, bankEur = 4_800.0, assetsEur = 3_000.0,
            liabilitiesEur = 2_500.0, estimated = true,
        )
        NetWorthOrigin.build(figures)?.let { NetWorthOriginCard(it) }
    }
}

/** The coin movements behind the note about estimated prices. */
@PreviewTest
@LightDark
@Composable
fun MovementsListPreview() = Themed {
    MovementsList(
        "3 coin movements predate the price history and are valued at the oldest known price: invested and profit are approximate.",
        listOf(
            TransferCost.Movement("ETH", LocalDate(2022, 5, 5), 1.25, 3_102.4),
            TransferCost.Movement("BOOST", LocalDate(2023, 11, 8), -26_195_957.31047, -118.2),
            TransferCost.Movement("BTC", LocalDate(2024, 9, 21), -0.00010604, -5.1),
        ),
    )
}

/** Holdings by place: one unfolded with a position whose history is incomplete, one closed. */
@PreviewTest
@LightDark
@Composable
fun DepotListPreview() = Themed {
    DepotList(
        depots = listOf(
            DepotRow(
                "kraken",
                listOf(
                    DepotPosition(1, "BTC", "BTC", 0.3, 24_000.0),
                    DepotPosition(2, "AI", "AI", 5.0, null),
                    DepotPosition(3, "LUNC", "LUNC", -0.003, 0.0),
                ),
            ),
            DepotRow("Girokonto", listOf(DepotPosition(4, "EUR", "Girokonto", 1_250.0, 1_250.0)), isBank = true),
            DepotRow("Binance", listOf(DepotPosition(5, "FUN", "FUN", -75.3, -0.2))),
        ),
        onPositionClick = { _, _ -> },
        initiallyOpen = setOf("kraken"),
    )
}

/** On a position opened from a depot: coins came there by transfer, so it has no profit of its own; below, the whole position. */
@PreviewTest
@LightDark
@Composable
fun DepotScopePreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        DepotScopeChips(DepotScope("kraken", only = true, costUnknown = true) {}, holding = true)
        DepotScopeChips(DepotScope("kraken", only = false, costUnknown = true) {}, holding = true)
    }
}

/** Accounts found without an entry: one named in a file, one by its transfers. */
@PreviewTest
@LightDark
@Composable
fun FoundAccountsPreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        FoundAccounts(
            found = FlowLines.parse(
                listOf(
                    "FX;Erika Muster;AT000000000000000061;tr;FILE;6;4200;2025-06-02;2026-08-10",
                    "FX;Erika Muster;DE000000000000000062;Binance;LINKS;2;730;2024-12-02;2025-01-02",
                ),
            ).found,
            onChange = { _, _ -> },
        )
    }
}

/** The question about one name's accounts: one kept for investing, one not answered yet. */
@PreviewTest
@LightDark
@Composable
fun SuggestedAccountsPreview() = Themed {
    Column(Modifier.padding(16.dp)) {
        SuggestedAccounts(
            suggested = FlowLines.parse(
                listOf(
                    "FQ;Erika Muster;AT000000000000000061;8;5600;2026-01-06;2026-12-03",
                    "FQ;Erika Muster;MT000000000000000062;62;9730;2024-07-01;2026-06-30",
                ),
            ).suggested,
            initial = mapOf("AT000000000000000061" to FlowLines.OwnUse.INVEST),
            onSave = {},
        )
    }
}

@PreviewTest
@LightDark
@Composable
fun LookThroughContentPreview() = Themed {
    val data = at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.parse(
        listOf(
            "LT;NORTH_AMERICA;6120;61.2",
            "LT;EUROPE;1730;17.3",
            "LT;CRYPTO;900;9",
            "LT;JAPAN;480;4.8",
            "LT;UNKNOWN;420;4.2",
            "LT;CASH;350;3.5",
            "LF;IE0003XJA0J9;5800;FETCHED",
            "LF;LU1829220216;420;NONE",
            "LTOT;10000",
        ),
    )
    LookThroughContent(
        state = LookThroughState(
                    dimension = at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension.REGION,
            data = data,
            funds = mapOf(
                "IE0003XJA0J9" to at.msd.friehs_bicha.cdcsvparser.price.FundSources.Fund(
                    "IE0003XJA0J9",
                    at.msd.friehs_bicha.cdcsvparser.price.FundSources.Issuer.AMUNDI,
                    fetchedDay = 20_795,
                ),
                "LU1829220216" to at.msd.friehs_bicha.cdcsvparser.price.FundSources.Fund("LU1829220216", swap = true),
            ),
            splits = emptyMap(),
            holdingNames = emptyMap(),
            fundNames = mapOf(
                "IE0003XJA0J9" to "Amundi Prime All Country World",
                "LU1829220216" to "Amundi MSCI All Country World",
            ),
        ),
        dimension = at.msd.friehs_bicha.cdcsvparser.app.LookThroughLines.Dimension.REGION,
        refreshing = false,
        onDimension = {},
        onEditSplit = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun AssistantContentPreview() = Themed {
    val used = at.msd.friehs_bicha.cdcsvparser.assistant.AssistantLoop.Used("spending (2026-05)", "CAT;GROCERIES;212.40;14", false)
    AssistantContent(
        entries = listOf(
            at.msd.friehs_bicha.cdcsvparser.assistant.AssistantViewModel.Entry(
                "Where did my money go in May?",
                at.msd.friehs_bicha.cdcsvparser.assistant.AssistantLoop.Outcome.Answer(
                    "You spent 292.40 EUR on the card in May: groceries 212.40 EUR (14 payments) and dining 80.00 EUR.",
                    emptyList(),
                    listOf(used),
                ),
            ),
            at.msd.friehs_bicha.cdcsvparser.assistant.AssistantViewModel.Entry("And in April?"),
        ),
        busy = true,
        host = "192.168.1.20",
        onAsk = {},
        onClear = {},
    )
}


/** The longest label / value texts of the app (German, a flat saving): no value may squeeze its label. */
@PreviewTest
@Preview(name = "de", widthDp = 411, showBackground = true, locale = "de", fontScale = 1f)
@Preview(name = "de-large", widthDp = 360, showBackground = true, locale = "de", fontScale = 1.3f)
@Composable
fun FireScreenFlatSavingPreview() = Themed {
    FireScreen(
        fire = at.msd.friehs_bicha.cdcsvparser.app.FireOverview.parse(
            listOf(
                "FI;4;1500;800;7.1;15;1990;60;2;1000;67;-;-;flat",
                "FN;92000;18000;MANUAL;0;450000;0.2044;800;MANUAL;-;-",
                "CO;36;60;139000;0;420",
            ),
        ),
        onSave = { true },
    )
}

/** Ten positions: every named slice has its own color, the small rest shares a neutral one. */
@PreviewTest
@LightDark
@Composable
fun AllocationDonutPreview() = Themed {
    val shares = listOf(3200.0, 1900.0, 1400.0, 1000.0, 800.0, 600.0, 450.0, 350.0, 200.0, 100.0)
    AllocationDonut(
        shares.mapIndexed { i, value ->
            at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow(
                walletId = i + 1, name = "Coin ${i + 1}", currencyType = "C${i + 1}", isFiatBuffer = false,
                amountText = "", assetValueText = "", percentText = null,
                trend = at.msd.friehs_bicha.cdcsvparser.ui.display.ProfitTrend.NEUTRAL, transactionCount = 1,
                amountValue = 1.0, assetValue = value, percentProfit = null, isOutside = false,
            )
        },
    )
}

/** The spending history alone: a month over the budget, the picked month shaded and named. */
@PreviewTest
@LightDark
@Composable
fun SpendingHistoryCardPreview() = Themed {
    val spent = listOf(410.0, 385.0, 520.0, 610.0, 295.0, 450.0, 480.0, 0.0, 530.0, 395.0, 440.0, 505.0)
    HistoryCard(
        history = SpendingLines.SpendHistory(spent.mapIndexed { i, eur -> YearMonth(2025, i + 1) to eur }, limitEur = 500.0),
        category = null,
        onSelect = {},
        month = YearMonth(2025, 4),
    )
}

/** Spending, fees, investing and saving stacked; one month spends more than it earns. */
@PreviewTest
@LightDark
@Composable
fun FlowBarsChartPreview() = Themed {
    val saved = listOf(700.0, 450.0, -300.0, 620.0, 800.0, 510.0)
    FlowBarsChart(
        periods = saved.mapIndexed { i, save ->
            FlowPeriod(
                label = "0${i + 1}/25", year = 2025, incomeEur = 2400.0, spendEur = 1250.0 + 60 * i, feesEur = 20.0, cashEur = 80.0,
                investEur = 400.0, internalEur = 0.0, saveEur = save, bank = true, partial = false, month = YearMonth(2025, i + 1),
            )
        },
        selected = 2,
        spendColor = MaterialTheme.colorScheme.error,
        otherColor = MaterialTheme.colorScheme.outline,
        investColor = MaterialTheme.colorScheme.primary,
        saveColor = MaterialTheme.colorScheme.secondary,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        gridColor = MaterialTheme.colorScheme.outlineVariant,
        a11yDescription = "",
        onSelect = {},
    )
}

@PreviewTest
@LightDark
@Composable
fun NetWorthBridgePreview() = Themed {
    NetWorthBridgeCard(
        listOf(
            NetWorthBridge.Bridge(
                period = NetWorthBridge.Period(NetWorthBridge.Kind.YEAR, 2025), from = LocalDate(2025, 1, 1), to = LocalDate(2025, 12, 31),
                startEur = 21000.0, endEur = 28400.0, incomeEur = 31200.0, spendingEur = -24100.0, marketEur = 1900.0, sheetEur = -1500.0,
                otherEur = -100.0, putInEur = 5200.0, bankFrom = null,
            ),
        ),
    )
}

/** The projection with its band and target; the month is pinned, else the axis moves with the calendar. */
@PreviewTest
@LightDark
@Composable
fun FireProjectionPreview() = Themed {
    ProjectionCard(
        FireOverview.parse(
            listOf(
                "FI;4;1500;800;7.1;15;1990;60;2;-;-;-;-", "FN;92000;18000;MANUAL;0;450000;0.2044;800;MANUAL;-;-",
                "PJ;1;108000;92000;107000;124000;0", "PJ;5;185000;138000;180000;236000;0.02", "PJ;10;312000;205000;298000;430000;0.2",
                "PJ;15;492000;300000;460000;740000;0.55", "AH;2025-06;81000", "AH;2025-09;86500", "AH;2025-12;91000",
            ),
        )!!,
        nominal = false,
        now = YearMonth(2026, 1),
    )
}
