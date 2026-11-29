package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.toRoute
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ParseScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SpendScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/** A one-shot UI effect of the parse screen. */
sealed interface ParseEvent {
    class Snack(@StringRes val text: Int, val arg: Any? = null, val long: Boolean = false) : ParseEvent
    object PopBack : ParseEvent
}

/**
 * Parse (overview) screen state for one visit of the destination: the typed
 * cards, the chart rows, the scope selections (they survive deep navigation
 * and returning, like the old fragment-instance state) and the one-shot
 * notes. The core feeds are collected for the ViewModel's lifetime, so a
 * return from a child screen does not re-fire the notes.
 */
class ParseViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {

    private val core = Core
    private val events = Channel<ParseEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    var isParsing by mutableStateOf(true)
        private set
    var data by mutableStateOf<ParseData?>(null)
        private set
    /** The first number of the P/L card (null = none) — the route maps it to the trend color. */
    var profitLossValue by mutableStateOf<Double?>(null)
        private set
    var attributionVisible by mutableStateOf(true)
        private set
    var dailySeries by mutableStateOf<List<String>>(emptyList())
        private set
    var walletSeries by mutableStateOf<List<String>>(emptyList())
        private set
    var currentPrices by mutableStateOf<Map<String, Double>>(emptyMap())
        private set
    /** Set once per visit: a no-internet card keeps the flag (a new import = a new visit). */
    var noInternet by mutableStateOf(false)
        private set
    /** The combined-view badge (file count, null = hidden); source of truth = the persisted selection. */
    var combinedFileCount by mutableStateOf<Int?>(null)
        private set
    /** The chart panel's wallet scope (currency); null = the aggregate view. */
    var chartWalletScope by mutableStateOf<String?>(null)
    /** The money-spent card's scope chip (a mixed model only); null = the model's default scope. */
    var spendScope by mutableStateOf<SpendScope?>(null)

    /** Consumed once: this visit was a re-upload of a content-identical file. */
    private var pendingDedupNote = savedStateHandle.toRoute<ParseRoute>().dedupNote
    private var pendingDuplicateSkips = 0L
    private var noteJob: Job? = null
    private var watchdog: Job? = null

    init {
        armWatchdog()
        refreshCombinedBadge()
    }

    val dataCursor = CoreFeed.Cursor()
    val seriesCursor = CoreFeed.Cursor()
    val errorCursor = CoreFeed.Cursor()

    // The counter is cumulative across runs: only a value newer than the
    // one at this visit's start counts as an error of this run.
    private val initialErrors = core.errorCounter.value ?: 0

    fun onSeries(series: at.msd.friehs_bicha.cdcsvparser.core.ChartSeries) {
        // The rows are the truth for the current file: a genuinely empty
        // series hides the panel again on file switches.
        dailySeries = series.daily
        walletSeries = series.wallet
        FileLog.d(TAG, "chartSeriesFeed changed: ${series.daily.size} daily, ${series.wallet.size} wallet rows")
        attachHistoryPass()
    }

    fun onErrorCount(count: Int) {
        if (count <= initialErrors) return
        watchdog?.cancel()
        FileLog.w(TAG, "errorCounter changed: $count")
        isParsing = false
        events.trySend(ParseEvent.Snack(R.string.error_while_parsing, long = true))
        events.trySend(ParseEvent.PopBack)
    }

    private fun armWatchdog() {
        watchdog?.cancel()
        watchdog = viewModelScope.launch {
            delay(PARSE_TIMEOUT_MS)
            // Gate on the live state: a settled parse never shows the warning.
            if (!isParsing) return@launch
            FileLog.w(TAG, "Parsing did not finish within $PARSE_TIMEOUT_MS ms; staying on the screen with the data we have.")
            isParsing = false
            events.send(ParseEvent.Snack(R.string.parsing_timeout, long = true))
        }
    }

    fun onData(posted: ParseData) {
        watchdog?.cancel()
        Benchmarker.stop()
        FileLog.d(TAG, "parsedDataFeed changed")
        attributionVisible = posted.attributionVisible
        if (posted.assets == "no internet connection") noInternet = true
        profitLossValue = posted.profitLoss?.let { firstNumber(it) }
        data = posted
        isParsing = false
        // The pipeline updates the selection right before its post.
        refreshCombinedBadge()
        val failed = core.lastFailedLines
        if (failed > 0) {
            events.trySend(ParseEvent.Snack(R.string.unparsable_lines_skipped, failed, long = true))
        }
        val duplicateSkips = core.lastDuplicateSkips
        if (duplicateSkips > 0L) pendingDuplicateSkips = duplicateSkips
        // Snackbars replace, they don't queue, and the skip note holds the
        // slot for SnackbarDuration.Long: debounce the one-shot notes off
        // the LAST post of the run so they land in a free slot.
        if (pendingDedupNote || pendingDuplicateSkips > 0L) {
            noteJob?.cancel()
            noteJob = viewModelScope.launch {
                delay(NOTE_DELAY_MS)
                if (pendingDedupNote) {
                    pendingDedupNote = false
                    events.send(ParseEvent.Snack(R.string.history_updated_existing))
                }
                if (pendingDuplicateSkips > 0L) {
                    val count = pendingDuplicateSkips
                    pendingDuplicateSkips = 0L
                    events.send(ParseEvent.Snack(R.string.duplicates_skipped, count, long = true))
                }
            }
        }
    }

    fun refreshCombinedBadge() {
        val count = PreferenceHelper.getCombinedSelection(App.instance).size
        combinedFileCount = count.takeIf { it > 0 }
    }

    /**
     * Combined import from the badge: this screen stays up and the data post
     * settles it, so the watchdog re-arms for the run. False = fewer than 2
     * of the files still exist.
     */
    fun importCombinedFromBadge(context: Context, fileNames: List<String>): Boolean {
        val selection = fileNames.filter { File(context.filesDir, it).isFile }
        if (selection.size < 2) {
            refreshCombinedBadge()
            return false
        }
        val mode = PreferenceHelper.getSelectedType(context).ordinal
        FileLog.d(TAG, "Import dispatched: combined ${selection.size} file(s) from the badge (mode $mode)")
        Benchmarker.start()
        core.importCombined(selection, mode)
        isParsing = true
        armWatchdog()
        return true
    }

    /** A plain single re-import from the badge's dialog (row tap). */
    fun importSingleFromBadge(context: Context, fileName: String): Boolean {
        if (!File(context.filesDir, fileName).isFile) return false
        val mode = PreferenceHelper.getSelectedType(context).ordinal
        FileLog.d(TAG, "Import dispatched: $fileName from the badge (mode $mode)")
        Benchmarker.start()
        core.importData(null, mode, fileName)
        isParsing = true
        armWatchdog()
        return true
    }

    /**
     * Attaches to the single process-wide price-history pass (zero new work
     * when the same request already runs / finished today). The intraday
     * frames end NOW for every export, and the intraday refinement runs only
     * for symbols the ledger still holds (a zero position is pure network
     * cost).
     */
    private fun attachHistoryPass() {
        val walletData = parseWalletSeries(walletSeries)
        val currencies = walletData.keys.toList()
        if (currencies.isEmpty()) return
        val startDay = walletData.values.flatten().minOf { it.date.toEpochDay() }
        val rangeDays = ((LocalDate.now().toEpochDay() - startDay).coerceAtLeast(0) + 1).toInt()
        val heldSymbols = walletData
            .filter { entry -> entry.value.last().balance != 0.0 || entry.value.last().bonus != 0.0 }
            .keys
            .toList()
        // The live prices the cards were valued with (pin for today's bucket).
        val assets = AssetValue.getInstance()
        currentPrices = currencies.mapNotNull { c -> assets.cachedPrice(c)?.let { c to it } }.toMap()
        PriceHistoryPass.ensureAll(currencies, rangeDays, LocalDate.now(), intradaySymbols = heldSymbols)
    }

    private fun firstNumber(formatted: String): Double? {
        val match = Regex("-?[\\d.]+").find(formatted) ?: return null
        return match.value.replace(",", ".").toDoubleOrNull()
    }

    private companion object {
        const val TAG = "ParseFragment"
        // Parsing takes well under a second; the budget covers the price
        // fetch, which can wait out CoinGecko's first (worst case 300 s)
        // rate-limit cooldown on a throttled egress IP.
        const val PARSE_TIMEOUT_MS = 300_000L
        // The long skip note (~2.7 s on screen) + margin.
        const val NOTE_DELAY_MS = 2_800L
    }
}

@Composable
fun ParseDestination(
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onWalletView: () -> Unit,
    onAllTransactions: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: ParseViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var badgeDialogOpen by rememberSaveable { mutableStateOf(false) }
    CollectWhileStarted(Core.parsedDataFeed, viewModel.dataCursor, viewModel::onData)
    CollectWhileStarted(Core.chartSeriesFeed, viewModel.seriesCursor, viewModel::onSeries)
    CollectWhileStarted(Core.errorCounter, viewModel.errorCursor, viewModel::onErrorCount)
    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is ParseEvent.Snack -> {
                    val text = if (event.arg != null) resources.getString(event.text, event.arg) else resources.getString(event.text)
                    launch {
                        snackbarHostState.showSnackbar(
                            text,
                            duration = if (event.long) SnackbarDuration.Long else SnackbarDuration.Short,
                        )
                    }
                }
                ParseEvent.PopBack -> onBack()
            }
        }
    }
    val positive = colorResource(R.color.trend_positive)
    val negative = colorResource(R.color.trend_negative)
    val neutral = colorResource(R.color.on_surface)
    val profitLossColor = viewModel.profitLossValue.let { v ->
        when {
            viewModel.data?.profitLoss == null -> Color.Unspecified
            v == null || v == 0.0 -> neutral
            v > 0 -> positive
            else -> negative
        }
    }
    ParseScreen(
        isParsing = viewModel.isParsing,
        data = viewModel.data,
        profitLossColor = profitLossColor,
        attributionVisible = viewModel.attributionVisible,
        dailySeries = viewModel.dailySeries,
        walletSeries = viewModel.walletSeries,
        // One process-wide pass publishes these shared states; every visit
        // observes the same objects (no second pass, no jumping counts).
        history = PriceHistoryPass.history.value,
        intraday = PriceHistoryPass.intraday.value,
        historyProgress = PriceHistoryPass.progress.value,
        currentPrices = viewModel.currentPrices,
        noInternet = viewModel.noInternet,
        spendScope = viewModel.spendScope,
        onSpendScopeChanged = { viewModel.spendScope = it },
        chartWalletScope = viewModel.chartWalletScope,
        onChartWalletScopeChanged = { viewModel.chartWalletScope = it },
        onFilterClick = onWalletView,
        onAllTransactionsClick = onAllTransactions,
        combinedFileCount = viewModel.combinedFileCount,
        onCombinedBadgeClick = { badgeDialogOpen = true },
        core = Core,
    )
    if (badgeDialogOpen) {
        val missing = resources.getString(R.string.history_file_missing)
        HistoryDialog(
            prechecked = true,
            onDismiss = { badgeDialogOpen = false },
            onSelect = { name ->
                badgeDialogOpen = false
                if (!viewModel.importSingleFromBadge(context, name)) {
                    viewModel.refreshCombinedBadge()
                }
            },
            onSelectCombined = { names ->
                badgeDialogOpen = false
                if (!viewModel.importCombinedFromBadge(context, names)) {
                    scope.launch { snackbarHostState.showSnackbar(missing, duration = SnackbarDuration.Long) }
                }
            },
            onDeleted = { viewModel.refreshCombinedBadge() },
            onPurged = { viewModel.refreshCombinedBadge() },
        )
    }
}
