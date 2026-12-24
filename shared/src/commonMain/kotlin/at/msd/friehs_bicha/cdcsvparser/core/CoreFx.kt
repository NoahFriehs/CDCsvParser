package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.atomicfu.atomic
import kotlin.concurrent.Volatile
import kotlinx.coroutines.IO

/**
 * Rows in another currency than EUR (Crypto.com, Kraken, BlockPit, mapped
 * CSVs): the core books them in EUR at each day's `<CUR>EUR=X` close. The
 * rates come from the stock price cache, handed over before every parse; a
 * parse that met a currency without rates fetches them in the background
 * and parses the model files once more.
 */
object CoreFx {
    private const val TAG = "CoreFx"

    private val _unconverted = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Native currency → rows still shown in that currency (no rate yet). */
    val unconverted: StateFlow<Map<String, Int>> = _unconverted

    internal val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    internal val fetching = atomic(false)

    /** The cached histories as core rate lines. */
    fun rateLines(tables: Map<String, Map<Long, Double>>): List<String> =
        tables.flatMap { (currency, daily) ->
            daily.entries.sortedBy { it.key }.map { (day, rate) -> "$currency;${LocalDate.fromEpochDays(day)};$rate" }
        }

    /** Currency -> the days the last parse had a rate for. */
    @Volatile private var handedDays: Map<String, Int> = emptyMap()

    /** The needed currencies with more days now than the last parse got (whoever fetched them). */
    internal fun gained(
        needs: Set<String>,
        cachedDays: Map<String, Int>,
        parsedWith: Map<String, Int> = handedDays,
    ): List<String> = needs.filter { (cachedDays[it] ?: 0) > (parsedWith[it] ?: 0) }

    /** Before a parse: the core converts with every cached history. */
    internal fun handCachedRates() {
        val tables = StockPriceStore.fxTables()
        handedDays = tables.mapValues { it.value.size }
        val taken = CoreService.setFxRates(rateLines(tables))
        if (taken > 0) FileLog.d(TAG, "Handed $taken FX rate(s) to the core.")
    }

    internal fun publish(needs: Map<String, Int>) {
        _unconverted.value = needs
    }

    /**
     * After a load without a parse: rows saved in their currency are parsed
     * again when a rate for one of them is cached by now.
     */
    fun reparseOnResume(needs: Map<String, Int>, cached: Map<String, Map<Long, Double>>): Boolean =
        needs.keys.any { cached[it].orEmpty().isNotEmpty() }
}

/**
 * After a parse that built the model (cpp-core thread): currencies the core
 * could not convert are fetched off the core thread; when that brings new
 * days, the model files are parsed again with them. Without new rates the
 * rows stay in their native currency and the overview says so.
 */
internal fun CoreService.followUpNativeFx() {
    val needs = CoreService.fxNeeds()
    CoreFx.publish(needs)
    if (needs.isEmpty() || !CoreFx.fetching.compareAndSet(false, true)) return
    FileLog.i("CoreFx", "No EUR rate yet for ${needs.entries.joinToString { "${it.key} (${it.value} rows)" }}; fetching.")
    val epoch = WipeEpoch.currentData()
    CoreFx.fetchScope.launch {
        try {
            needs.keys.forEach { StockPriceStore.refreshFxSync(it) }
            val gained = CoreFx.gained(needs.keys, StockPriceStore.fxTables().mapValues { it.value.size })
            if (gained.isEmpty()) {
                FileLog.w("CoreFx", "No new EUR rates for ${needs.keys}; the rows stay unconverted.")
            } else if (WipeEpoch.currentData() == epoch) {
                launchUnlessWiped { reparseModelForFx() }
            }
        } finally {
            CoreFx.fetching.value = false
        }
    }
}

/**
 * After the saved state loaded without a parse (cpp-core thread): rows saved
 * before their rate was cached are parsed again with the cached rates; a
 * currency without one is fetched as after an import.
 */
internal fun CoreService.resumeNativeFx() {
    val needs = CoreService.fxNeeds()
    if (needs.isEmpty()) {
        CoreFx.publish(needs)
        return
    }
    if (CoreFx.reparseOnResume(needs, StockPriceStore.fxTables())) {
        FileLog.i("CoreFx", "Saved rows in ${needs.keys} have cached EUR rates now; parsing the model again.")
        if (reparseModelForFx()) return
    }
    followUpNativeFx()
}

/** Parses the model files again (the fast-start rebuild path), so the new rates apply; false = no file. */
private fun CoreService.reparseModelForFx(): Boolean {
    val dir = AppDirs.filesDir
    val files = ImportPrefs.modelFiles.filter { Path(dir, it).exists() }
    when {
        files.size >= 2 -> parseCombinedSelection(files, AppTypePrefs.selectedType.ordinal, savedModel = true)
        files.size == 1 -> rebuildCppStateFrom(Path(dir, files[0]))
        else -> {
            FileLog.w("CoreFx", "New EUR rates, but no model file to parse again; the next import converts.")
            return false
        }
    }
    return true
}
