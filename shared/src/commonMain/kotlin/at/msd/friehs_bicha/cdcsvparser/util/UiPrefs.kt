package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_BENCHMARK_KIND
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_BENCHMARK_NAME
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_NET_WORTH_FROM
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.ALLOCATION_EXPANDED
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.ASSISTANT_CONSENT_HOST
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_BENCHMARK
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_INTERVAL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_PART
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_SCOPE
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.CHART_VIEW
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.DELTA_BASIS_30D
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.DISPLAY_CURRENCY
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LANGUAGE
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.PRIVACY_MODE
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.RAISE_ALERTS
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.SECURE_SCREENS
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.WRAPUP_HIDE_SMALL
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.WRAPUP_MIN_PERCENT

/** What the screens remember: chart choices, privacy, the wrap-up filter, the display currency. */
object UiPrefs {
    /** The Main summary delta chip's basis: true = 30 days ago, false = 24 hours (default). */
    var deltaBasis30d: Boolean
        get() = PreferenceStore.bool(DELTA_BASIS_30D, false)
        set(value) = PreferenceStore.write(DELTA_BASIS_30D, value)

    /** The wallet tab's allocation donut is unfolded (default: folded). */
    var allocationExpanded: Boolean
        get() = PreferenceStore.bool(ALLOCATION_EXPANDED, false)
        set(value) = PreferenceStore.write(ALLOCATION_EXPANDED, value)

    /** The value chart's benchmark symbol ("" = none). */
    var chartBenchmark: String
        get() = PreferenceStore.str(CHART_BENCHMARK) ?: ""
        set(value) = PreferenceStore.write(CHART_BENCHMARK, value)

    /** COIN / STOCK of a picked benchmark ("" = a preset, or typed: guessed). */
    var chartBenchmarkKind: String
        get() = PreferenceStore.str(CHART_BENCHMARK_KIND) ?: ""
        set(value) = PreferenceStore.write(CHART_BENCHMARK_KIND, value)

    var chartBenchmarkName: String
        get() = PreferenceStore.str(CHART_BENCHMARK_NAME) ?: ""
        set(value) = PreferenceStore.write(CHART_BENCHMARK_NAME, value)

    /** The main chart's interval (a TimeFrame name); null = never picked. */
    val chartInterval: String?
        get() = PreferenceStore.str(CHART_INTERVAL)

    fun setChartInterval(name: String) = PreferenceStore.write(CHART_INTERVAL, name)

    /** The part the main chart sums (a ChartPart name; "" = all). */
    var chartPart: String
        get() = PreferenceStore.str(CHART_PART) ?: ""
        set(value) = PreferenceStore.write(CHART_PART, value)

    /** The main chart's lines and range as last shown (a ChartView text; "" = never changed). */
    var chartView: String
        get() = PreferenceStore.str(CHART_VIEW) ?: ""
        set(value) = PreferenceStore.write(CHART_VIEW, value)

    /** The one coin or security the main chart shows ("" = the whole portfolio). */
    var chartScope: String
        get() = PreferenceStore.str(CHART_SCOPE) ?: ""
        set(value) = PreferenceStore.write(CHART_SCOPE, value)

    /** The day (ISO) the net worth's change counts from in the main chart; "" = the shown range's start. */
    var chartNetWorthFrom: String
        get() = PreferenceStore.str(CHART_NET_WORTH_FROM) ?: ""
        set(value) = PreferenceStore.write(CHART_NET_WORTH_FROM, value)

    /** The host the user agreed to send the assistant's figures to; another endpoint asks again. null = never agreed. */
    val assistantConsentHost: String?
        get() = PreferenceStore.str(ASSISTANT_CONSENT_HOST)

    fun setAssistantConsentHost(host: String) = PreferenceStore.write(ASSISTANT_CONSENT_HOST, host)

    /** Privacy mode: amounts and quantities masked on screen (default off). */
    var privacyMode: Boolean
        get() = PreferenceStore.bool(PRIVACY_MODE, false)
        set(value) = PreferenceStore.write(PRIVACY_MODE, value)

    /** Screen protection on every screen that shows money (default on). */
    var secureScreens: Boolean
        get() = PreferenceStore.bool(SECURE_SCREENS, true)
        set(value) = PreferenceStore.write(SECURE_SCREENS, value)

    /** The wrap-up hides movers below [wrapUpMinPercent] of the portfolio (default on). */
    var wrapUpHideSmall: Boolean
        get() = PreferenceStore.bool(WRAPUP_HIDE_SMALL, true)
        set(value) = PreferenceStore.write(WRAPUP_HIDE_SMALL, value)

    /** The wrap-up's mover threshold as typed, in percent (default "1"). */
    var wrapUpMinPercent: String
        get() = PreferenceStore.str(WRAPUP_MIN_PERCENT) ?: "1"
        set(value) = PreferenceStore.write(WRAPUP_MIN_PERCENT, value)

    /** A direct debit that got dearer posts a notification (default off). */
    var raiseAlerts: Boolean
        get() = PreferenceStore.bool(RAISE_ALERTS, false)
        set(value) = PreferenceStore.write(RAISE_ALERTS, value)

    /** The language of the app on a PC ("de", "en"); "" = the system's. Read at the start. */
    var language: String
        get() = PreferenceStore.str(LANGUAGE) ?: ""
        set(value) = PreferenceStore.write(LANGUAGE, value)

    /** The currency amounts are shown in (ISO code; "EUR" = the core's own). */
    var displayCurrency: String
        get() = PreferenceStore.str(DISPLAY_CURRENCY) ?: "EUR"
        set(value) = PreferenceStore.write(DISPLAY_CURRENCY, value)
}
