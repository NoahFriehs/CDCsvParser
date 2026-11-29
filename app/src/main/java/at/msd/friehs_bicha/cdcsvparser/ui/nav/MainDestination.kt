package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.core.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.MainScreen
import at.msd.friehs_bicha.cdcsvparser.ui.compose.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date

/** History file names are the upload timestamp in this pattern (+ ".csv"). */
const val HISTORY_FILE_PATTERN = "yyyy-MM-dd-HH-mm-ss"

/**
 * Main screen state: the summary hero (the core's snapshot headline + the
 * point-in-time delta chip), the sign-in state and the newest history entry.
 * The import dispatch (SAF pick, history row, combined selection) lives here
 * too; the route shows the progress dialog and navigates.
 */
class MainViewModel(private val core: CoreSource = Core) : ViewModel() {

    var chartSeries by mutableStateOf<ChartSeries?>(null)
        private set
    var sheetLines by mutableStateOf<List<String>>(emptyList())
        private set
    var basis by mutableStateOf(DeltaBasis.DAY)
        private set
    var summary by mutableStateOf<SummaryDelta?>(null)
        private set
    var isSignedIn by mutableStateOf(FirebaseAuth.getInstance().currentUser != null)
        private set
    var newestHistoryFile by mutableStateOf<String?>(null)
        private set

    val seriesCursor = CoreFeed.Cursor()

    /** The sheet's stock holdings, read together with [sheetLines]. */
    private var stockHoldings: List<StockHoldingLine> = emptyList()

    init {
        refreshSheetLines()
    }

    /**
     * Re-reads the snapshot lines + the holdings. The reads join the
     * cpp-core thread, which an import keeps busy for seconds: never on
     * the main thread.
     */
    fun refreshSheetLines() {
        viewModelScope.launch {
            val (lines, holdings) = withContext(Dispatchers.IO) {
                CoreService.netWorthSnapshot() to
                    CoreService.sheetLines(StockHoldingLine.KIND).mapNotNull { StockHoldingLine.parse(it) }
            }
            stockHoldings = holdings
            sheetLines = lines
        }
    }

    /** Every core post (fast-start readiness, a new import, a price pass) re-reads the snapshot lines. */
    fun onChartSeries(series: ChartSeries) {
        chartSeries = series
        refreshSheetLines()
        attachSummaryHistoryPass(series)
    }

    fun onResume(context: Context) {
        // The cards + headline are from the last price pass; re-post in the
        // background when the cache holds newer or no longer fresh prices.
        core.refreshPricesIfStale()
        isSignedIn = FirebaseAuth.getInstance().currentUser != null
        newestHistoryFile = newestHistoryDisplayName(context)
        // The delta-basis toggle lives on the settings destination.
        basis = if (PreferenceHelper.getDeltaBasis30d(context)) DeltaBasis.THIRTY_DAYS else DeltaBasis.DAY
    }

    fun refreshHistory(context: Context) {
        newestHistoryFile = newestHistoryDisplayName(context)
    }

    private fun attachSummaryHistoryPass(series: ChartSeries) {
        val walletDays = parseWalletSeries(series.wallet)
        val currencies = walletDays.keys.toList()
        if (currencies.isEmpty()) return
        val startDay = walletDays.values.flatten().minOf { it.date }
        val rangeDays = ((LocalDate.now().toEpochDay() - startDay.toEpochDay()).coerceAtLeast(0) + 1).toInt()
        PriceHistoryPass.ensureAll(currencies, rangeDays, null)
    }

    /** Rebuilds the hero from the series, the published history, the basis and the snapshot lines. */
    fun rebuildSummary(history: Map<String, at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices>) {
        val series = chartSeries
        if (series == null) {
            summary = null
            return
        }
        val currencies = parseWalletSeries(series.wallet).keys.toList()
        if (currencies.isEmpty()) {
            summary = null
            return
        }
        summary = SummaryDelta.deltaChipSnapshot(
            walletSeries = series.wallet,
            history = history.mapValues { it.value.points },
            livePrices = AssetValue.getInstance().getPricesFromCache(currencies),
            today = LocalDate.now(),
            basis = basis,
            sheetLines = sheetLines,
            stockHoldings = stockHoldings,
            stockHistory = StockPriceStore.history(),
            stockPrices = StockPriceStore.currentPrices(),
        )
    }

    /** Imports a history file; false = it is gone. */
    fun importHistoryFile(context: Context, fileName: String): Boolean {
        val file = historyFiles(context).find { it.name == fileName } ?: return false
        dispatchImport(context, file)
        return true
    }

    /** Imports a combined selection; false = fewer than 2 of the files still exist. */
    fun importCombined(context: Context, fileNames: List<String>): Boolean {
        val existing = historyFiles(context).mapTo(HashSet()) { it.name }
        val selection = fileNames.filter { it in existing }
        if (selection.size < 2) return false
        val mode = PreferenceHelper.getSelectedType(context).ordinal
        FileLog.d(TAG, "Import dispatched: combined ${selection.size} file(s) (mode $mode)")
        Benchmarker.start()
        core.importCombined(selection, mode)
        saveToCloudIfSignedIn()
        return true
    }

    /**
     * Copies a SAF pick into private storage and imports it. A
     * content-identical re-upload refreshes the existing entry instead of
     * duplicating it; returns true for that case (the dedup note).
     */
    @SuppressLint("SimpleDateFormat")
    fun importPicked(context: Context, uri: Uri): Boolean {
        val lines = FileUtil.getFileContentFromUri(context, uri)
        val incomingBytes = (lines.joinToString("\n") + "\n").toByteArray()
        val duplicate = HistoryFileUtil.findIdentical(historyFiles(context), incomingBytes)
        val importFile = if (duplicate != null) {
            duplicate.setLastModified(System.currentTimeMillis())
            FileLog.i(TAG, "Dedup: re-upload content-identical to ${duplicate.name}; refreshing the entry.")
            duplicate
        } else {
            val filename = SimpleDateFormat(HISTORY_FILE_PATTERN).format(Date()) + ".csv"
            try {
                context.openFileOutput(filename, Context.MODE_PRIVATE).use { fos ->
                    for (element in lines) {
                        fos.write(element.toByteArray())
                        fos.write("\n".toByteArray())
                    }
                }
            } catch (e: IOException) {
                FileLog.e(TAG, "Error while writing to file: $e")
            }
            File(context.filesDir, filename)
        }
        dispatchImport(context, importFile)
        return duplicate != null
    }

    fun loadFromCloud() {
        core.loadFromCloud()
    }

    private fun dispatchImport(context: Context, file: File) {
        val mode = PreferenceHelper.getSelectedType(context).ordinal
        FileLog.d(TAG, "Import dispatched: ${file.name} (${file.length()} bytes, mode $mode)")
        Benchmarker.start()
        core.importData(null, mode, file.name)
        saveToCloudIfSignedIn()
    }

    /** A signed-in user's cloud copy follows every import (queued after the parse on the cpp-core thread). */
    private fun saveToCloudIfSignedIn() {
        if (FirebaseAuth.getInstance().currentUser != null) core.saveToCloud()
    }

    companion object {
        private const val TAG = "MainFragment"

        fun historyFiles(context: Context): List<File> =
            (context.filesDir.listFiles() ?: emptyArray()).filter { it.isFile && it.name.endsWith(".csv") }

        @SuppressLint("SimpleDateFormat")
        fun newestHistoryDisplayName(context: Context): String? {
            val newest = historyFiles(context).maxByOrNull { it.lastModified() }?.name ?: return null
            val raw = newest.removeSuffix(".csv")
            val display = SimpleDateFormat("d.M. HH:mm")
            return runCatching { display.format(SimpleDateFormat(HISTORY_FILE_PATTERN).parse(raw)!!) }.getOrDefault(raw)
        }
    }
}

@Composable
fun MainDestination(
    snackbarHostState: SnackbarHostState,
    showProgress: (Boolean) -> Unit,
    onParse: (dedupNote: Boolean) -> Unit,
    onNetWorth: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: MainViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    val fileMissing = stringResource(R.string.history_file_missing)
    val parseError = stringResource(R.string.error_while_parsing)
    val historyDeleted = stringResource(R.string.history_deleted)
    fun snack(message: String, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(message, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) {
            showProgress(false)
            return@rememberLauncherForActivityResult
        }
        try {
            val dedup = viewModel.importPicked(context, uri)
            showProgress(false)
            onParse(dedup)
        } catch (e: Exception) {
            showProgress(false)
            FileLog.e("MainFragment", "Error handling selected file: $e")
            snack(e.message ?: parseError, long = true)
        }
    }

    CollectWhileStarted(Core.chartSeriesFeed, viewModel.seriesCursor, viewModel::onChartSeries)
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume(context)
        onPauseOrDispose { }
    }
    val history = PriceHistoryPass.history.value
    // New stock quotes move the core's net worth: re-read the snapshot lines.
    val stockVersion by StockPriceStore.version.collectAsState()
    LaunchedEffect(stockVersion) { viewModel.refreshSheetLines() }
    LaunchedEffect(viewModel.chartSeries, history, viewModel.basis, viewModel.sheetLines) {
        viewModel.rebuildSummary(history)
    }

    MainScreen(
        summary = viewModel.summary,
        isSignedIn = viewModel.isSignedIn,
        newestHistoryFile = viewModel.newestHistoryFile,
        onUploadClick = {
            showProgress(true)
            pickFile.launch("*/*")
        },
        onHistoryClick = { historyOpen = true },
        onLoadFromDbClick = {
            viewModel.loadFromCloud()
            onParse(false)
        },
        onNetWorthClick = onNetWorth,
    )

    if (historyOpen) {
        HistoryDialog(
            prechecked = false,
            onDismiss = { historyOpen = false },
            onSelect = { name ->
                historyOpen = false
                if (viewModel.importHistoryFile(context, name)) onParse(false) else snack(fileMissing)
            },
            onSelectCombined = { names ->
                historyOpen = false
                if (viewModel.importCombined(context, names)) onParse(false) else snack(fileMissing)
            },
            onDeleted = {
                viewModel.refreshHistory(context)
                snack(historyDeleted)
            },
            onPurged = { count ->
                viewModel.refreshHistory(context)
                snack(resources.getString(R.string.history_purged_count, count))
            },
        )
    }
}
