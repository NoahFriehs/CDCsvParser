package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import at.msd.friehs_bicha.cdcsvparser.core.CloudBackup
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusy
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.please_wait
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Motion
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.HoldingsSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.AssistantScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.CloudQuestionDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.SettingsPage
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.FlowsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.IncomeScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.SpendingScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.WrapUpScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.ManualScreen
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SecureWhileShown
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberReduceMotion
import org.jetbrains.compose.resources.stringResource

/**
 * The single-activity shell: one top bar (the destination's title, up), the
 * bottom bar of the four tabs, one snackbar host, the import progress dialog
 * and the NavHost of every destination.
 *
 * Each tab is a nested graph. The Overview stack always stays at the bottom
 * of the back stack; switching tabs pops (and saves) only the tab being
 * left, so back from any tab root lands on the open overview.
 *
 * [showLoginFirst] = the very first start on this device (the sign-in
 * screen opens over the overview).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost(showLoginFirst: Boolean) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val shellScope = rememberCoroutineScope()
    // Not saveable: the pick's processing runs in this composition's scope, so a
    // recreated activity has nothing left that would ever clear a restored flag.
    var progressVisible by remember { mutableStateOf(false) }
    // A Holdings section another tab asked for, applied once by the Holdings root.
    var holdingsRequest by remember { mutableStateOf<HoldingsSection?>(null) }
    // The Flows top bar's "money flow" action, handled (and reset) by the screen.
    var flowSankeyRequest by remember { mutableStateOf(false) }
    var flowSankeyPossible by remember { mutableStateOf(false) }
    /** The open position's name for the app bar; null = the route's own title. */
    var positionTitle by remember { mutableStateOf<String?>(null) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val routeClass = destination?.let { d -> NavChrome.titles.keys.firstOrNull { d.hasRoute(it) } }
    // Destinations outside the tab graphs (the transaction detail) keep the
    // tab they were opened from.
    var lastTab by rememberSaveable { mutableStateOf(TopTab.OVERVIEW) }
    LaunchedEffect(backStackEntry) {
        val entry = backStackEntry ?: return@LaunchedEffect
        // Such an entry remembers its tab: coming back to it from a link into
        // another tab must not leave that one selected.
        lastTab = openedFrom(entry) ?: lastTab.also { tab -> stateOf(entry)?.set(OPENED_FROM, tab.name) }
    }
    val currentTab = backStackEntry?.let(::openedFrom) ?: lastTab
    val isTabRoot = TopTab.entries.any { routeClass == it.root::class }
    val canGoUp = !isTabRoot && navController.previousBackStackEntry != null && backStackEntry != null

    LaunchedEffect(Unit) {
        if (showLoginFirst) navController.navigate(LoginRoute)
    }
    LaunchedEffect(Unit) {
        ScreenRequest.screen.collect { asked ->
            if (asked == null) return@collect
            navController.navigate(asked.route) { launchSingleTop = true }
            ScreenRequest.done(asked)
        }
    }
    val coreBusyText = stringResource(Res.string.core_busy)
    LaunchedEffect(Unit) {
        CoreBusy.events.collect { snackbarHostState.showSnackbar(coreBusyText) }
    }

    val cloudQuestion by CloudBackup.question.collectAsState()
    cloudQuestion?.let { question ->
        CloudQuestionDialog(
            onAdd = if (!question.canAdd) null else ({
                CloudBackup.close()
                ImportDispatch.loadCloudAndAdd()
            }),
            onReplace = {
                CloudBackup.close()
                CoreService.replaceCloud()
            },
            onLater = CloudBackup::close,
        )
    }

    // Motion: fade each destination in, direction-neutral (the text-based
    // UiAutomator tests never observe a moving frame); none when the user
    // disabled animations.
    val reduceMotion = rememberReduceMotion()
    val enter: EnterTransition = if (reduceMotion) EnterTransition.None else
        fadeIn(tween(Motion.DESTINATION_FADE_MS, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)))

    fun backToOverview() {
        navController.popBackStack(OverviewRoute, inclusive = false)
    }

    val tabStack = remember(navController) { NavTabStack(navController) }

    fun shownTab(): TopTab = navController.currentBackStackEntry?.let(::openedFrom) ?: lastTab

    fun selectTab(tab: TopTab) {
        val from = shownTab()
        TabSwitch.select(tabStack, tab, from)
        if (tab == from) TabReselect.fire(tab)
    }

    /** The Holdings tab's root on [section] (the stack's drill-downs closed). */
    fun showHoldings(section: HoldingsSection) {
        holdingsRequest = section
        TabSwitch.openRoot(tabStack, TopTab.HOLDINGS, shownTab())
    }

    /** After an import started: the overview's root, where the run shows. */
    fun showOverview() {
        // The history screen did its job: it must not come back with the tab's saved stack.
        if (navController.currentDestination?.hasRoute(HistoryRoute::class) == true) navController.popBackStack()
        selectTab(TopTab.OVERVIEW)
        backToOverview()
    }

    ImportHost(
        snackbarHostState = snackbarHostState,
        showProgress = { progressVisible = it },
        onDispatched = ::showOverview,
        openHistory = { navController.navigate(HistoryRoute) },
    ) { imports ->
        CompositionLocalProvider(LocalSnackbarHost provides snackbarHostState) {
            // The position detail gets a large title that collapses as its list scrolls.
            val largeTitle = routeClass == AssetsFilterRoute::class
            val barState = rememberTopAppBarState()
            LaunchedEffect(backStackEntry?.id) {
                barState.heightOffset = 0f
                barState.contentOffset = 0f
            }
            val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(barState)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth >= RAIL_FROM
                // The same places at every width: a resized window keeps its screens.
                Row {
                    if (wide && NavChrome.showsBottomBar(routeClass)) AppRail(currentTab, onSelect = ::selectTab)
                    Scaffold(
                        modifier = (if (largeTitle) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection) else Modifier).weight(1f),
                        // The activity root already pads for the system bars.
                        contentWindowInsets = WindowInsets(0),
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            AppTopBar(
                                routeClass = routeClass,
                                entry = backStackEntry,
                                positionTitle = positionTitle,
                                largeTitle = largeTitle,
                                scrollBehavior = scrollBehavior,
                                onUp = if (canGoUp) ({ navController.navigateUp() }) else null,
                                onPickFile = imports.pickFile,
                                onSankey = if (flowSankeyPossible) ({ flowSankeyRequest = true }) else null,
                            )
                        },
                        bottomBar = {
                            if (!wide && NavChrome.showsBottomBar(routeClass)) {
                                AppBottomBar(currentTab, onSelect = ::selectTab)
                            }
                        },
                    ) { padding ->
                        NavHost(
                            navController = navController,
                            startDestination = OverviewTab,
                            // Every screen ends above the keyboard; the bottom bar it covers is not counted twice.
                            // A line of text over a whole desktop window cannot be read.
                            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding()
                                .fillMaxSize().wrapContentWidth().widthIn(max = if (NavChrome.fillsWindow(routeClass)) MAX_CARDS_WIDTH else MAX_CONTENT_WIDTH),
                            enterTransition = { enter },
                            exitTransition = { ExitTransition.None },
                            popEnterTransition = { enter },
                            popExitTransition = { ExitTransition.None },
                        ) {
                            navigation<OverviewTab>(startDestination = OverviewRoute) {
                                composable<OverviewRoute> {
                                    SecureWhileShown()
                                    OverviewDestination(
                                        snackbarHostState = snackbarHostState,
                                        imports = imports,
                                        onNetWorth = { navController.navigate(NetWorthRoute) },
                                        onHoldings = ::showHoldings,
                                        onWalletClick = { navController.navigate(AssetsFilterRoute(it)) },
                                        onSpending = { navController.navigate(SpendingRoute) },
                                        shellScope = shellScope,
                                    )
                                }
                            }
                            navigation<HoldingsTab>(startDestination = HoldingsRoute) {
                                composable<HoldingsRoute> {
                                    SecureWhileShown()
                                    HoldingsDestination(
                                        request = holdingsRequest,
                                        onRequestHandled = { holdingsRequest = null },
                                        onWalletClick = { navController.navigate(AssetsFilterRoute(it)) },
                                        onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) },
                                        onDepotPositionClick = { id, depot -> navController.navigate(AssetsFilterRoute(id, depot)) },
                                        onOpenSpending = { navController.navigate(SpendingRoute) },
                                        onImport = imports.pickFile,
                                    )
                                }
                                composable<AssetsFilterRoute> { entry ->
                                    SecureWhileShown()
                                    val route = entry.toRoute<AssetsFilterRoute>()
                                    AssetsFilterDestination(
                                    route.walletId,
                                    route.depot,
                                    onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) },
                                    onTitle = { positionTitle = it },
                                    onGone = { navController.popBackStack() },
                                )
                                }
                            }
                            navigation<ActivityTab>(startDestination = TransactionsRoute) {
                                composable<TransactionsRoute> {
                                    SecureWhileShown()
                                    TransactionsDestination(
                                        onImport = imports.pickFile,
                                        onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) },
                                        onEditManual = { navController.navigate(ManualRoute(it)) },
                                    )
                                }
                            }
                            navigation<MoreTab>(startDestination = MoreRoute) {
                                composable<MoreRoute> {
                                    MoreDestination(
                                        onNetWorth = { navController.navigate(NetWorthRoute) },
                                        onHistory = imports.openHistory,
                                        onLoadFromDb = {
                                            ImportDispatch.loadFromCloud()
                                            showOverview()
                                        },
                                        onManual = { navController.navigate(ManualRoute()) },
                                        onSpending = { navController.navigate(SpendingRoute) },
                                        onWrapUp = { navController.navigate(WrapUpRoute) },
                                        onTax = { navController.navigate(TaxRoute) },
                                        onIncome = { navController.navigate(IncomeRoute) },
                                        onFlows = { navController.navigate(FlowsRoute) },
                                        onAssistant = { navController.navigate(AssistantRoute) },
                                        onSettings = { navController.navigate(SettingsRoute) },
                                        onAbout = { navController.navigate(AboutRoute) },
                                    )
                                }
                                composable<SettingsRoute> {
                                    SettingsDestination(
                                        snackbarHostState = snackbarHostState,
                                        onLogin = { navController.navigate(LoginRoute) },
                                        onSignedOut = ::backToOverview,
                                        shellScope = shellScope,
                                        onOpenPage = { navController.navigate(SettingsPageRoute(it.name)) },
                                        onOpenNotifications = { navController.navigate(AlertsRoute) },
                                    )
                                }
                                composable<SettingsPageRoute> { entry ->
                                    SettingsDestination(
                                        snackbarHostState = snackbarHostState,
                                        onLogin = { navController.navigate(LoginRoute) },
                                        onSignedOut = ::backToOverview,
                                        shellScope = shellScope,
                                        page = settingsPageOf(entry.toRoute<SettingsPageRoute>().page),
                                    )
                                }
                                composable<AlertsRoute> {
                                    SecureWhileShown()
                                    AlertsDestination(onOpenData = { navController.navigate(SettingsPageRoute(SettingsPage.DATA.name)) })
                                }
                                composable<ManualRoute> { entry ->
                                    SecureWhileShown()
                                    ManualScreen(entry.toRoute<ManualRoute>().entryId)
                                }
                                composable<SpendingRoute> {
                                    SecureWhileShown()
                                    SpendingScreen(
                                        onImport = imports.pickFile,
                                        onOpenRows = { label, ids -> navController.navigate(DrillRowsRoute(label, ids)) },
                                    )
                                }
                                composable<WrapUpRoute> {
                                    SecureWhileShown()
                                    WrapUpScreen(onImport = imports.pickFile)
                                }
                                composable<TaxRoute> {
                                    SecureWhileShown()
                                    TaxScreen(
                                        onOpenRows = { label, ids -> navController.navigate(DrillRowsRoute(label, ids.toList())) },
                                        onImport = imports.pickFile,
                                    )
                                }
                                composable<IncomeRoute> {
                                    SecureWhileShown()
                                    IncomeScreen(
                                        onOpenRows = { label, ids -> navController.navigate(DrillRowsRoute(label, ids.toList())) },
                                        onImport = imports.pickFile,
                                    )
                                }
                                composable<FlowsRoute> {
                                    SecureWhileShown()
                                    // A tap while the figures still load must not open the sheet on the next visit.
                                    DisposableEffect(Unit) {
                                        onDispose {
                                            flowSankeyRequest = false
                                            flowSankeyPossible = false
                                        }
                                    }
                                    FlowsScreen(
                                        onImport = imports.pickFile,
                                        sankeyRequest = flowSankeyRequest,
                                        onSankeyRequestHandled = { flowSankeyRequest = false },
                                        onSankeyPossible = { flowSankeyPossible = it },
                                    )
                                }
                                composable<AssistantRoute> {
                                    SecureWhileShown()
                                    AssistantScreen(onOpenAiSettings = { navController.navigate(SettingsPageRoute(SettingsPage.AI.name)) })
                                }
                                composable<AboutRoute> { AboutDestination() }
                            }
                            // Shared by the Overview and More stacks.
                            composable<NetWorthRoute> {
                                SecureWhileShown()
                                NetWorthDestination(
                                    onTrackedAssetsClick = { showHoldings(HoldingsSection.WALLETS) },
                                    onFireClick = { navController.navigate(FireRoute) },
                                )
                            }
                            composable<FireRoute> { entry ->
                                // The Net worth entry below owns the view model (and its returns series).
                                val owner = remember(entry) {
                                    runCatching { navController.getBackStackEntry<NetWorthRoute>() }.getOrDefault(entry)
                                }
                                SecureWhileShown()
                                FireDestination(viewModel(owner) { NetWorthViewModel() })
                            }
                            // Shared by the Overview (empty state) and More stacks.
                            composable<HistoryRoute> { HistoryScreen(imports) }
                            // Pushed by Tax and Income in the More stack.
                            composable<DrillRowsRoute> { entry ->
                                SecureWhileShown()
                                DrillRowsDestination(
                                    ids = entry.toRoute<DrillRowsRoute>().ids.toSet(),
                                    onTransactionClick = { navController.navigate(TransactionDetailRoute(it)) },
                                )
                            }
                            // Shared by the Holdings, Activity and More stacks.
                            composable<TransactionDetailRoute> { entry ->
                                SecureWhileShown()
                                val route = entry.toRoute<TransactionDetailRoute>()
                                TransactionDetailDestination(
                                    route.transactionId,
                                    onGone = { navController.popBackStack() },
                                    onEditManual = { navController.navigate(ManualRoute(it)) },
                                )
                            }
                            composable<LoginRoute> {
                                LoginDestination(
                                    snackbarHostState = snackbarHostState,
                                    onSignUp = { navController.navigate(SignUpRoute) },
                                    onDone = ::backToOverview,
                                )
                            }
                            composable<SignUpRoute> { SignUpDestination(onDone = ::backToOverview) }
                        }
                    }
                }
            }
        }
    }

    if (progressVisible) ProgressDialog()
}

/** Saved with an entry outside the tab graphs: the tab it was opened from. */
private const val OPENED_FROM = "openedFrom"

/** The tab [entry] belongs to; null = outside the tab graphs and not shown before. */
private fun openedFrom(entry: NavBackStackEntry): TopTab? = tabOf(entry.destination)
    ?: stateOf(entry)?.get<String>(OPENED_FROM)?.let { name -> TopTab.entries.firstOrNull { it.name == name } }

/** The saved state of [entry]; null once it is closed (a composition can still hold it for a frame), where the access throws. */
private fun stateOf(entry: NavBackStackEntry) = runCatching { entry.savedStateHandle }.getOrNull()

private class NavTabStack(private val nav: NavController) : TabStack {
    private fun onStack(route: Any) = runCatching { nav.getBackStackEntry(route) }.isSuccess

    override fun has(tab: TopTab) = onStack(tab.graph)

    override fun hasRoot(tab: TopTab) = onStack(tab.root)

    override fun popToRoot(tab: TopTab) =
        // Already there: the pop would answer false.
        nav.currentDestination?.hasRoute(tab.root::class) == true || nav.popBackStack(tab.root, inclusive = false)

    override fun popTab(tab: TopTab, save: Boolean) {
        nav.popBackStack(tab.graph, inclusive = true, saveState = save)
    }

    override fun open(tab: TopTab, restore: Boolean) {
        nav.navigate(tab.graph) {
            launchSingleTop = true
            restoreState = restore
        }
    }
}

/** The tab whose graph holds [destination]; null outside the tab graphs. */
private fun tabOf(destination: NavDestination?): TopTab? {
    val hierarchy = destination?.hierarchy ?: return null
    return TopTab.entries.firstOrNull { tab -> hierarchy.any { it.hasRoute(tab.graph::class) } }
}

/** From this width on the tabs stand at the side (Material's medium window). */
private val RAIL_FROM = 600.dp
private val MAX_CONTENT_WIDTH = 840.dp

/** Columns of cards and a list with its detail. */
private val MAX_CARDS_WIDTH = 2000.dp

/** The blocking "Please wait" dialog while the file picker / import dispatch runs. */
@Composable
internal fun ProgressDialog() {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Surface(shape = androidx.compose.material3.MaterialTheme.shapes.medium) {
            Row(
                modifier = Modifier.padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator()
                Text(stringResource(Res.string.please_wait))
            }
        }
    }
}

/** The settings category of a route argument; null = unknown (the list). */
internal fun settingsPageOf(name: String): SettingsPage? = SettingsPage.entries.firstOrNull { it.name == name }
