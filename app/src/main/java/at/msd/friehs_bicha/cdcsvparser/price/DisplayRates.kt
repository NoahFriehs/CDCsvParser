package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper

/**
 * Feeds [DisplayCurrency] from the setting and the FX cache (Yahoo's
 * `<CUR>EUR=X` chart, the same source the stock prices convert with).
 * Blocking - call off the main thread.
 */
object DisplayRates {
    private const val TAG = "DisplayRates"

    /** The setting with the cached rate, then a refresh when it is stale. */
    fun loadAndRefresh(context: Context) {
        val before = DisplayCurrency.state.value
        val code = PreferenceHelper.getDisplayCurrency(context)
        applyCached(code)
        if (code != "EUR" && StockPriceStore.refreshFxSync(code)) applyCached(code)
        // The posted overview / wallet texts were formatted with the old rate.
        if (DisplayCurrency.state.value != before) orBusy { CoreService.repostForDisplay() }
    }

    /** The saved display currency at its cached rate (no network): a background pass formats with it. */
    fun applySaved(context: Context) = applyCached(PreferenceHelper.getDisplayCurrency(context))

    /** Switches the display to [code] (saved) and fetches its rate if needed. */
    fun select(context: Context, code: String) {
        PreferenceHelper.setDisplayCurrency(context, code)
        loadAndRefresh(context)
        if (code != "EUR" && !DisplayCurrency.converting) {
            FileLog.w(TAG, "No $code rate yet: amounts stay in EUR until one arrives.")
        }
    }

    private fun applyCached(code: String) {
        val fx = if (code == "EUR") null else StockPriceStore.fxRate(code)
        DisplayCurrency.apply(code, fx?.first, fx?.second.orEmpty())
    }
}
