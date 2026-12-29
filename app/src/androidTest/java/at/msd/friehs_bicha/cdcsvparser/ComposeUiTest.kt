package at.msd.friehs_bicha.cdcsvparser

import android.content.ContentValues
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.app.NotificationManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import at.msd.friehs_bicha.cdcsvparser.alerting.Notifier
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.GoalLine
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.app.NonFinancialAssetLine
import at.msd.friehs_bicha.cdcsvparser.app.PriceAlertLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.heldAlertSymbols
import at.msd.friehs_bicha.cdcsvparser.core.manualDelete
import at.msd.friehs_bicha.cdcsvparser.core.manualUpsert
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_developer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.about_us
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_price_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_add_for_position
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assistant_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_open
import at.msd.friehs_bicha.cdcsvparser.shared.resources.backtest_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_cumulative_spent_cd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_interval
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options_series
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_wallet_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.display_currency_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_undo
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_card_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_investable
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_back_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_open_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goal_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_selection_end
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_look_through
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_wallets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.holdings_tab_watchlist
import at.msd.friehs_bicha.cdcsvparser.shared.resources.invested_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liability_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_anthropic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.login
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_spend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_import
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_preview_summary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_liabilities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_tracked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.parsing_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.priceAttribution
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profit_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_week
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_three_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_ytd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_bonus
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_portfolio_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_display_privacy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_notifications
import at.msd.friehs_bicha.cdcsvparser.shared.resources.signup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_activity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_holdings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_overview
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gains
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_quarter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_week
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_edit_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.use_app_without_login
import at.msd.friehs_bicha.cdcsvparser.shared.resources.watchlist_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_spending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wrapup_title
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.assistantAgreement
import at.msd.friehs_bicha.cdcsvparser.util.AppTypePrefs
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import java.io.File
import java.util.Locale
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

private const val HISTORY_PASS_COMPLETE_MARKER = "History pass complete"

/**
 * UI smoke tests (3.5) for the Compose screen tree. Deliberately
 * network-light: a tiny deterministic BlockPit CSV drives the parse flow and
 * assertions only rely on what the core computes from the CSV alone (row
 * count, posted overview structure), never on live crypto prices, so no
 * CoinGecko 429 rate limit can flake a test. The parse posts its map once
 * the (optional) price fetch finishes - the only network wait - and the
 * budget below covers the worst documented cooldown (45 s).
 *
 * Interaction is pure UiAutomator (no Espresso): on the API 37 dev-preview
 * image Espresso's InputManagerEventInjectionStrategy crashes
 * (android.hardware.input.InputManager.getInstance was removed), which
 * wedges the Compose test rule's idle hook and every Espresso.onIdle.
 * UiAutomator reads the same accessibility tree the user (and screen
 * readers) see and also reaches dialog windows.
 */
class ComposeUiTest {

    private lateinit var scenario: ActivityScenario<StartingActivity>

    private val target
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun str(res: StringResource) = runBlocking { getString(res) }

    /**
     * Writes the test CSV and the app type *before* the app starts, because
     * the main screen snapshots the files dir at composition time - a file
     * created later does not make the history button appear.
     */
    @Before
    fun setUp() {
        val csv = File(target.filesDir, "2026-01-15-12-00-00.csv")
        csv.writeText(
            "Date (UTC);Integration Name;Label;Outgoing Asset;Outgoing Amount;" +
                "Incoming Asset;Incoming Amount;Fee Asset (optional);" +
                "Fee Amount (optional);Comment (optional);Trx. ID (optional);" +
                "Source Type;Source Name\n" +
                "15.01.2026 10:00:00;UI Test Wallet;Trade;EUR;50;BTC;0.5;;;" +
                "UI test purchase;ui-tx-1;Manual;CITest\n" +
                "20.01.2026 11:00:00;UI Test Wallet;Deposit;;;ETH;0.1;;;" +
                "UI test deposit;ui-tx-2;Manual;CITest\n",
        )
        // A second upload with 8 coins (deliberately NO BTC/ETH,
        // so a still-running pass of another test cannot pollute this
        // test's per-symbol fetch counts).
        File(target.filesDir, "2026-02-10-09-00-00.csv").writeText(
            "Date (UTC);Integration Name;Label;Outgoing Asset;Outgoing Amount;" +
                "Incoming Asset;Incoming Amount;Fee Asset (optional);" +
                "Fee Amount (optional);Comment (optional);Trx. ID (optional);" +
                "Source Type;Source Name\n" +
                "15.01.2026 10:00:00;UI Pass Wallet;Deposit;;;SOL;2.5;;;" +
                "pass-1;ui-pass-1;Manual;CITest\n" +
                "15.01.2026 10:05:00;UI Pass Wallet;Deposit;;;XRP;10;;;" +
                "pass-2;ui-pass-2;Manual;CITest\n" +
                "15.01.2026 10:10:00;UI Pass Wallet;Deposit;;;ADA;20;;;" +
                "pass-3;ui-pass-3;Manual;CITest\n" +
                "15.01.2026 10:15:00;UI Pass Wallet;Deposit;;;DOGE;50;;;" +
                "pass-4;ui-pass-4;Manual;CITest\n" +
                "15.01.2026 10:20:00;UI Pass Wallet;Deposit;;;LTC;0.3;;;" +
                "pass-5;ui-pass-5;Manual;CITest\n" +
                "15.01.2026 10:25:00;UI Pass Wallet;Deposit;;;AVAX;0.8;;;" +
                "pass-6;ui-pass-6;Manual;CITest\n" +
                "15.01.2026 10:30:00;UI Pass Wallet;Deposit;;;LINK;1.2;;;" +
                "pass-7;ui-pass-7;Manual;CITest\n" +
                "15.01.2026 10:35:00;UI Pass Wallet;Deposit;;;MATIC;40;;;" +
                "pass-8;ui-pass-8;Manual;CITest\n",
        )
        // A bank statement over two years: Cash flow draws nothing without one.
        File(target.filesDir, BANK_FILE).writeText(
            BANK_HEADER +
                listOf("02.11.2024" to "2000,00", "10.11.2024" to "-40,00", "02.02.2025" to "2100,00", "11.03.2025" to "-55,00")
                    .mapIndexed { i, (day, eur) ->
                        "\"$day\";\"UI Bank Partner $i\";\"\";\"\";\"\";\"\";\"$eur\";\"EUR\";\"UI bank row\";\"UIB$i\";\"\";" +
                            "\"$day\";\"\";\"\";\"\";\"\";\"\";\"\";\"Girokonto\";\"AT000000000000000001\";\"\";\"\"\n"
                    }.joinToString(""),
        )
        // Belt and braces: the core also detects BlockPit from the file
        // header, but set the intended type anyway (BlockPit imports run
        // on the C++ core - the only compute path).
        AppTypePrefs.selectedType = AppType.BlockPit

        scenario = ActivityScenario.launch(StartingActivity::class.java)
        InstrumentationRegistry.getArguments().getString("lang")?.let { awaitAppLanguage(it) }
    }

    /**
     * The lane names the language it set: a leg must not pass in another one.
     * Checked after the launch - without an activity the process falls back
     * to the system language.
     */
    private fun awaitAppLanguage(expected: String) {
        val deadline = System.currentTimeMillis() + 10_000
        while (Locale.getDefault().language != expected && System.currentTimeMillis() < deadline) sleep(100)
        assertEquals("app language", expected, Locale.getDefault().language)
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    private fun waitFor(by: BySelector, message: String, timeout: Long = TIMEOUT_MS): UiObject2 {
        // Half the budget on the cached tree, the rest on a fresh one.
        val obj = device.wait(Until.findObject(by), timeout / 2)
            ?: run {
                clearA11yCache()
                device.wait(Until.findObject(by), timeout - timeout / 2)
            }
        assertNotNull("$message - screen had: ${visibleTexts()}", obj)
        return obj
    }

    /**
     * Drops this connection's cached accessibility nodes. A lazy list that
     * fills in during a tab switch can be drawn while the cache still
     * holds the empty list (no content-change event refreshed it); a
     * fresh query sees the rows. No-op below API 34.
     */
    private fun clearA11yCache() {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
        }
    }

    /** [x1, y1, x2, y2] of the a11y root window (the first dump node). */
    private fun screenBounds(): IntArray? {
        val out = java.io.ByteArrayOutputStream()
        device.dumpWindowHierarchy(out)
        val root = Regex("bounds=\"\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]\"")
            .find(out.toString(Charsets.UTF_8)) ?: return null
        return IntArray(4) { root.groupValues[it + 1].toInt() }
    }

    /** [x1, y1, x2, y2] of the first a11y node with exactly [text], or null. */
    private fun a11yBoundsOf(text: String): IntArray? {
        val out = java.io.ByteArrayOutputStream()
        device.dumpWindowHierarchy(out)
        val node = Regex(
            "<node [^>]*?text=\"" + Regex.escape(text) +
                "\"[^>]*?bounds=\"\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]\""
        ).find(out.toString(Charsets.UTF_8)) ?: return null
        return IntArray(4) { node.groupValues[it + 1].toInt() }
    }

    /**
     * The series chip row is the only chart row that scrolls horizontally;
     * the chips beyond the viewport are absent from the a11y
     * window hierarchy. Locate the row's band through the first chip (which
     * is at rest right after the taps) and swipe left until the last chip
     * is revealed - a no-op when everything already fits. Each swipe is
     * followed by a settle wait: a raw swipe ends as a fling, and the next
     * input (or a11y snapshot) must not race its momentum.
     */
    private fun swipeSeriesRowToLeft() {
        // The chip node only is the 'Alle' text view - the row itself spans
        // the full screen width, so swipe across the whole screen on the
        // row's band (a chip-width "swipe" would not clear the touch slop).
        val chip = a11yBoundsOf(str(Res.string.series_all)) ?: return
        val screen = screenBounds() ?: return
        val cy = (chip[1] + chip[3]) / 2
        // The final chip is the Σ toggle - always present, and its a11y
        // label is the localised content-description, not the glyph.
        val lastVisible = By.desc(str(Res.string.chart_cumulative_spent_cd))
        repeat(3) {
            if (device.findObject(lastVisible) != null) return
            device.swipe(screen[2] - 100, cy, 100, cy, 60)
            sleep(500)
        }
    }

    /** Opens the chart options sheet (series, interval, benchmark, wallets); no-op when open. */
    private fun openChartOptions() {
        if (device.findObject(By.text(str(Res.string.chart_options_series))) != null) return
        tap(waitForScrolling(By.desc(str(Res.string.chart_options)), "chart options button not visible"))
        waitText(str(Res.string.chart_options_series))
        sleep(300)
    }

    /** Closes the chart options sheet; no-op when closed. */
    private fun closeChartOptions() {
        // A back press can land on an open menu or a sheet still animating in: retry.
        repeat(3) {
            if (device.findObject(By.text(str(Res.string.chart_options_series))) == null) return
            device.pressBack()
            device.wait(Until.gone(By.text(str(Res.string.chart_options_series))), 3_000)
        }
    }

    /** Visible texts for failure diagnostics (whole on-screen a11y tree). */
    private fun visibleTexts(max: Int = 25): String {
        val out = java.io.ByteArrayOutputStream()
        device.dumpWindowHierarchy(out)
        // Texts plus content descriptions (merged rows carry theirs there).
        val texts = Regex("(text|content-desc)=\"([^\"]+)\"")
            .findAll(out.toString(Charsets.UTF_8))
            .map { it.groupValues[2] }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        return if (texts.isEmpty()) "(none)" else texts.take(max).joinToString(" | ")
    }

    /** Condition-based sleep (UiAutomator 2.3.x has no raw wait). */
    private fun sleep(millis: Long) {
        device.wait(Until.findObject(By.text("sleep_marker_unused")), millis)
    }

    private fun tap(obj: UiObject2) {
        obj.click()
        device.waitForIdle()
    }

    /**
     * A transaction row by its description. Rows are merged a11y nodes with
     * an explicit content description (description, date, amount); under
     * host load their merged `text` can lag behind while the description is
     * already set, so the description is the stable handle.
     */
    private fun transactionRow(description: String): BySelector =
        By.desc(Pattern.compile(".*" + Pattern.quote(description) + " .*"))

    private fun transactionRows(description: String): List<UiObject2> =
        device.findObjects(transactionRow(description))

    private fun waitText(text: String, timeout: Long = TIMEOUT_MS): UiObject2 =
        waitFor(By.text(text), "expected text '$text'", timeout)

    /**
     * Waits for [by], scrolling in between polls: the parse overview is a
     * scrollable column and its lower parts (the chart, the attribution)
     * sit below the fold - a plain wait can never see them. Scrolls toward
     * the end first and turns around when a swipe moves nothing: a target
     * ABOVE the current position (the panel header after the footer was
     * reached) is only on screen in a tall enough viewport otherwise.
     */
    private fun waitForScrolling(by: BySelector, message: String, timeout: Long = 60_000): UiObject2 {
        val deadline = System.currentTimeMillis() + timeout
        var towardEnd = true
        var before = visibleTexts(max = 200)
        while (System.currentTimeMillis() < deadline) {
            val obj = device.findObject(by)
            if (obj != null) return obj
            if (towardEnd) scrollUpOnce() else scrollDownOnce()
            sleep(400)
            val after = visibleTexts(max = 200)
            if (after == before) towardEnd = !towardEnd
            before = after
        }
        throw AssertionError("$message - screen had: ${visibleTexts()}")
    }

    /**
     * A tab of a scrollable tab row, swiping the row left from [anchor]
     * (a tab that is on screen) until [text] shows up.
     */
    private fun waitForTab(text: String, anchor: String): UiObject2 {
        // The anchor may scroll away with the row: take its height once.
        val y = waitText(anchor).visibleBounds.centerY()
        repeat(4) {
            if (device.wait(Until.findObject(By.text(text)), 2_000) != null) return@repeat
            device.swipe(device.getDisplayWidth() * 4 / 5, y, device.getDisplayWidth() / 5, y, 10)
        }
        // A swiped row may still be settling: find the tab again once it stopped.
        device.waitForIdle()
        sleep(500)
        return waitText(text)
    }

    /** One long upward swipe in the card/chip area (well above the chart). */
    private fun scrollUpOnce() {
        // UiAutomator 2.3: no UiDevice.screenResolution anymore.
        val w = device.getDisplayWidth()
        val h = device.getDisplayHeight()
        device.swipe(w / 2, (h * 0.55).toInt(), w / 2, (h * 0.22).toInt(), 12)
    }

    /** The reverse swipe: back toward the top of the column. */
    private fun scrollDownOnce() {
        val w = device.getDisplayWidth()
        val h = device.getDisplayHeight()
        device.swipe(w / 2, (h * 0.22).toInt(), w / 2, (h * 0.55).toInt(), 12)
    }

    /** Waits (polling) until [text] is no longer on screen. */
    private fun waitTextGone(text: String, deadlineMs: Long) {
        val deadline = System.currentTimeMillis() + deadlineMs
        while (System.currentTimeMillis() < deadline) {
            if (device.findObject(By.text(text)) == null) return
            sleep(1_000)
        }
        throw AssertionError(
            "Text '$text' still on screen after ${deadlineMs} ms - screen had: ${visibleTexts()}",
        )
    }

    /** Waits until any expected screen text is visible (splash/login in between). */
    private fun waitAny(vararg texts: String) {
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline) {
            if (texts.any { device.findObject(By.text(it)) != null }) return
            sleep(1_000)
        }
        throw AssertionError("None of $texts became visible within 60 s")
    }

    /** Lands on the Overview tab from either the login screen or a warm start. */
    private fun ensureOnOverview() {
        waitAny(str(Res.string.use_app_without_login), str(Res.string.tab_more))
        val loginSkip = device.findObject(By.text(str(Res.string.use_app_without_login)))
        if (loginSkip != null) {
            tap(loginSkip)
        }
        waitText(str(Res.string.tab_more))
    }

    /**
     * Opens a row of the More list; it runs past the fold on a short screen,
     * so scroll for the row. A tap on a still-flinging list only stops the
     * fling: let it settle, find the row again and tap once more if the
     * list is still up.
     */
    private fun openFromMore(row: StringResource) {
        tap(waitText(str(Res.string.tab_more)))
        val label = By.text(str(row))
        val missing = "'${str(row)}' row not on More"
        waitForScrolling(label, missing)
        repeat(3) {
            device.waitForIdle()
            sleep(600)
            tap(waitForScrolling(label, missing))
            if (leftMoreList()) return
        }
        throw AssertionError("'${str(row)}' did not open - screen had: ${visibleTexts()}")
    }

    /** The More list shows its label twice (app-bar title and bottom bar), a page opened from it does not. */
    private fun leftMoreList(): Boolean {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            // A stale tree would send the next tap onto the opened page.
            clearA11yCache()
            if (device.findObjects(By.text(str(Res.string.tab_more))).size < 2) return true
            sleep(200)
        }
        return false
    }

    /** More -> History: the upload history dialog, reachable whatever the overview shows. */
    private fun openHistoryDialog() {
        openFromMore(Res.string.history)
    }

    /**
     * Opens the history dialog, taps the test upload row and waits until the
     * parse screen posted its overview ("Parsing your file…" is gone).
     */
    private fun parseTestUpload() {
        openHistoryDialog()

        // The row's meta line carries the raw file name.
        tap(
            waitFor(
                By.textContains("2026-01-15-12-00-00.csv"),
                "history row not found",
            ),
        )

        // Wait for the posted overview instead of the transient "Parsing
        // your file…" indicator: with a warm price cache the parse finishes
        // in well under a second and the indicator is never observed.
        // (The spend-chart section only appears once the map was posted.)
        waitFor(
            By.desc(str(Res.string.chart_options)),
            "parse overview not posted",
            180_000,
        )
        // The overview stays up across imports: an earlier model satisfies
        // the wait above, so also wait for this run to settle.
        waitTextGone(str(Res.string.parsing_text), 180_000)
    }

    @Test
    fun overviewOffersTheUploadAction() {
        ensureOnOverview()
        // The app-bar action: there whether the overview is empty or loaded.
        waitFor(By.desc(str(Res.string.upload_file)), "upload action not visible")
    }

    @Test
    fun historySelectionCompletesParseAndPostsOverview() {
        ensureOnOverview()
        parseTestUpload()
        // Posted overview structure (independent of live prices). The
        // metric cards sit under the chart panel - below the fold on a
        // short screen (the CI AVD), so scroll for them.
        waitForScrolling(By.text(str(Res.string.invested_label)), "invested card not posted")
        // Crypto was detected in the file -> the provider attribution
        // shows — at the very bottom of the column, so scroll for it. The
        // source list comes from the resource, so a renamed provider cannot
        // leave the test waiting for an old name.
        val sources = str(Res.string.priceAttribution).replace(Regex("<[^>]+>"), "").substringAfterLast('\n').trim()
        waitForScrolling(
            By.textContains(sources),
            "price attribution not posted",
        )
        waitForScrolling(By.desc(str(Res.string.chart_options)), "chart panel header not posted")
        // The range row sits under the chart; the series chips are in the options sheet.
        waitForScrolling(By.text(str(Res.string.range_all)), "range row not posted")
        openChartOptions()
        // On a narrow screen the Invested chip sits beyond the row's viewport.
        if (device.findObject(By.text(str(Res.string.invested_label))) == null) swipeSeriesRowToLeft()
        waitText(str(Res.string.invested_label))
        closeChartOptions()
    }

    @Test
    fun parsedTransactionListShowsExactlyTheTwoTestRows() {
        ensureOnOverview()
        parseTestUpload()
        tap(waitText(str(Res.string.tab_activity)))
        // Exactly the two rows of the test file (purchase + deposit) - a
        // pure CSV assertion, no price involved. The wallet name is CSV
        // content, hence a literal, not an app string resource.
        val deadline = System.currentTimeMillis() + 30_000
        var rows = transactionRows("UI Test Wallet")
        while (rows.size < 2 && System.currentTimeMillis() < deadline) {
            sleep(500)
            clearA11yCache()
            rows = transactionRows("UI Test Wallet")
        }
        assertEquals("rows - screen had: ${visibleTexts()}", 2, rows.size)
    }

    @Test
    fun emojiLabelCrossesTheJniBoundaryIntact() {
        ensureOnOverview()
        parseTestUpload()
        // A 4-byte character is not Modified UTF-8: it must reach the core
        // and come back as the same Kotlin string.
        val label = "Car \uD83D\uDE97 \u00E4"
        val line = "A;ui-emoji;$label;VEHICLE;5000;2020-01-01T12:00:00;-"
        val deadline = System.currentTimeMillis() + 30_000
        var stored = CoreService.sheetUpsert(line)
        while (!stored && System.currentTimeMillis() < deadline) {
            sleep(500)
            stored = CoreService.sheetUpsert(line)
        }
        try {
            assertTrue("sheet upsert refused (no live core?)", stored)
            val lines = CoreService.sheetLines("A").filter { it.startsWith("A;ui-emoji;") }
            assertEquals(1, lines.size)
            assertEquals(label, lines[0].split(";")[2])
        } finally {
            CoreService.sheetDeleteEntry("Aui-emoji")
        }
    }

    @Test
    fun settingsScreenShowsControls() {
        ensureOnOverview()
        openFromMore(Res.string.settings)
        // The category list; each category opens its own page.
        listOf(Res.string.settings_account, Res.string.settings_page_data, Res.string.settings_page_notifications)
            .forEach { waitText(str(it)) }
        tap(waitText(str(Res.string.settings_page_data)))
        waitText(str(Res.string.keep_data_local))
    }

    @Test
    fun bottomBarShowsTheFourTabsAndEachTabItsTitle() {
        ensureOnOverview()
        listOf(Res.string.tab_overview, Res.string.tab_holdings, Res.string.tab_activity, Res.string.tab_more)
            .forEach { waitText(str(it)) }
        // A tab root shows its label twice: the bottom-bar item and the app-bar title.
        listOf(Res.string.tab_activity, Res.string.tab_holdings, Res.string.tab_more).forEach { tab ->
            tap(waitText(str(tab)))
            val deadline = System.currentTimeMillis() + 10_000
            while (device.findObjects(By.text(str(tab))).size < 2 && System.currentTimeMillis() < deadline) {
                sleep(300)
            }
            assertEquals("title of ${str(tab)} - screen had: ${visibleTexts()}", 2, device.findObjects(By.text(str(tab))).size)
        }
    }

    @Test
    fun backFromAnotherTabReturnsToTheOpenOverview() {
        ensureOnOverview()
        parseTestUpload()
        tap(waitText(str(Res.string.tab_activity)))
        waitFor(transactionRow("UI Test Wallet"), "no 'UI Test Wallet' row")
        // Activity -> Holdings replaces the Activity stack; back still lands on the overview.
        tap(waitText(str(Res.string.tab_holdings)))
        sleep(500)
        device.pressBack()
        waitFor(By.desc(str(Res.string.chart_options)), "chart panel not posted")
    }

    @Test
    fun holdingsTabCarriesThreeFixedTabs() {
        ensureOnOverview()
        tap(waitText(str(Res.string.tab_holdings)))
        listOf(Res.string.holdings_tab_wallets, Res.string.holdings_tab_look_through, Res.string.holdings_tab_watchlist)
            .forEach { waitText(str(it)) }
    }

    @Test
    fun watchlistTabOpensTheBacktest() {
        ensureOnOverview()
        tap(waitText(str(Res.string.tab_holdings)))
        tap(waitForTab(str(Res.string.holdings_tab_watchlist), str(Res.string.holdings_tab_wallets)))
        if (device.wait(Until.findObject(By.text(str(Res.string.watchlist_help))), 5_000) == null) {
            tap(waitText(str(Res.string.holdings_tab_watchlist)))
        }
        waitText(str(Res.string.watchlist_help))
        tap(waitText(str(Res.string.backtest_open)))
        waitText(str(Res.string.backtest_title))
        waitText(str(Res.string.backtest_amount))
        device.pressBack()
        waitText(str(Res.string.watchlist_help))
    }

    @Test
    fun moreTabReachesTheMonthlyWrapUp() {
        ensureOnOverview()
        openFromMore(Res.string.wrapup_title)
        // Either the month's cards or the no-data hint - both are the screen.
        waitAny(str(Res.string.wrapup_spending), str(Res.string.wrapup_empty))
    }

    @Test
    fun swipingOneManualEntryAwayKeepsTheOthers() {
        ensureOnOverview()
        val shops = listOf("UI shop A", "UI shop B", "UI shop C", "UI shop D")
        val ids = shops.indices.map { "ui-swipe-$it" }
        fun stored() = CoreService.sheetLines(ManualTxLine.KIND).mapNotNull { ManualTxLine.parse(it)?.id }.filter { it in ids }
        shops.forEachIndexed { i, shop ->
            assertTrue(CoreService.manualUpsert("T;${ids[i]};2026-01-0${9 - i}T10:00:00;SPEND;$shop;1;1;-"))
        }
        try {
            openFromMore(Res.string.manual_title)
            val first = waitFor(By.textContains(shops[0]), "the first entry is not listed").visibleBounds
            // Away from the edge: a swipe that starts there is the back gesture.
            val w = device.getDisplayWidth()
            device.swipe(w * 4 / 5, first.centerY(), w / 10, first.centerY(), 15)
            // The note names the entry its undo brings back.
            val entry = "${str(Res.string.manual_type_spend)} · ${shops[0]}"
            waitText(runBlocking { getString(Res.string.entry_deleted, entry) }, timeout = 10_000)
            // A second row dismissed by the first one's state would follow at once.
            sleep(2_000)
            assertEquals(ids.drop(1).toSet(), stored().toSet())
            tap(waitText(str(Res.string.entry_undo)))
            waitFor(By.textContains(shops[0]), "the undo did not bring the entry back")
            assertEquals(ids.toSet(), stored().toSet())
        } finally {
            stored().forEach { CoreService.manualDelete(it) }
        }
    }

    private fun openNetWorth() {
        ensureOnOverview()
        parseTestUpload()
        // The hero card is titled Net worth once the sheet has entries, Tracked assets before.
        waitAny(str(Res.string.networth_title), str(Res.string.networth_row_tracked))
        tap(
            device.findObject(By.text(str(Res.string.networth_title)))
                ?: waitText(str(Res.string.networth_row_tracked)),
        )
    }

    /** One balance-sheet editor of the Net worth screen: its texts and its lines in the core. */
    private class EntryEditor(
        val kind: String,
        val help: StringResource,
        val add: StringResource,
        val dialog: StringResource,
        val save: StringResource,
        val invalid: StringResource,
    )

    /** The core's fields of the entry labelled [label]; null = not stored. */
    private fun storedEntry(kind: String, label: String): List<String>? =
        CoreService.sheetLines(kind).map(LiabilityLine::splitLine).firstOrNull { it.getOrNull(2) == label }

    /** The [text] nearest to the editor's help text, above or [below] it: other sections use the same words. */
    private fun inEditor(editor: EntryEditor, text: String, below: Boolean): UiObject2 {
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline) {
            waitForScrolling(By.text(str(editor.help)), "'${str(editor.help)}' not on Net worth")
            // A section still opening moves its rows: judge where they came to rest.
            sleep(600)
            val help = device.findObject(By.text(str(editor.help)))?.visibleBounds ?: continue
            val found = device.findObjects(By.text(text)).filter {
                if (below) it.visibleBounds.top >= help.bottom else it.visibleBounds.bottom <= help.top + SLOP
            }
            (if (below) found.minByOrNull { it.visibleBounds.top } else found.maxByOrNull { it.visibleBounds.bottom })?.let { return it }
            if (below) scrollUpOnce() else scrollDownOnce()
        }
        throw AssertionError("'$text' not in the editor - screen had: ${visibleTexts()}")
    }

    /** Taps [text] once it rests: a dialog that loses its error line shrinks, and a cached node still has the old place. */
    private fun tapSettled(text: String) {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        var before: Rect? = null
        while (System.currentTimeMillis() < deadline) {
            clearA11yCache()
            val bounds = waitText(text).visibleBounds
            if (bounds == before) break
            before = bounds
            sleep(300)
        }
        tap(waitText(text))
    }

    /** Types [texts] into the dialog's fields, by their place from the top. */
    private fun fillDialog(texts: Map<Int, String>) = texts.forEach { (index, text) ->
        waitFor(By.clazz(EDIT_TEXT), "no field in the dialog")
        device.findObjects(By.clazz(EDIT_TEXT)).sortedBy { it.visibleBounds.top }[index].text = text
        device.waitForIdle()
    }

    /**
     * Adds an entry through [editor]'s dialog and changes it: an empty dialog
     * is refused, a filled one lands in the core as the fields after the label
     * ([stored]), and saving [changed] keeps the entry's id.
     */
    private fun saveThroughTheDialog(
        editor: EntryEditor,
        typed: Map<Int, String>,
        stored: List<String>,
        changed: Pair<Int, String>,
    ) {
        val label = typed.getValue(0)
        try {
            tap(inEditor(editor, str(editor.add), below = false))
            waitText(str(editor.dialog))
            tapSettled(str(editor.save))
            waitText(str(editor.invalid))

            fillDialog(typed)
            tapSettled(str(editor.save))
            waitTextGone(str(editor.dialog), 30_000)
            val first = storedEntry(editor.kind, label)
            assertNotNull("'$label' did not reach the core", first)
            assertEquals(stored, first!!.drop(3).take(stored.size))

            tap(inEditor(editor, label, below = true))
            waitText(str(editor.dialog))
            fillDialog(mapOf(changed))
            tapSettled(str(editor.save))
            waitTextGone(str(editor.dialog), 30_000)
            val second = storedEntry(editor.kind, label)
            assertEquals("the change made another entry", first[1], second?.get(1))
            assertTrue("the change did not land: $second", changed.second in second!!.drop(3))
        } finally {
            storedEntry(editor.kind, label)?.let { CoreService.sheetDeleteEntry(editor.kind + it[1]) }
        }
    }

    @Test
    fun assetDialogSavesAndChangesAnEntry() {
        openNetWorth()
        tap(waitForScrolling(By.text(str(Res.string.networth_row_assets)), "assets row not on Net worth"))
        val editor = EntryEditor(
            NonFinancialAssetLine.KIND, Res.string.assets_help, Res.string.assets_add,
            Res.string.asset_dialog_title, Res.string.assets_save, Res.string.assets_invalid,
        )
        // Field 1 is the category picker.
        saveThroughTheDialog(editor, mapOf(0 to "UI entry car", 2 to "7000"), listOf("OTHER", "7000"), 2 to "6500")
    }

    @Test
    fun liabilityDialogSavesAndChangesAnEntry() {
        openNetWorth()
        tap(waitForScrolling(By.text(str(Res.string.networth_row_liabilities)), "liabilities row not on Net worth"))
        val editor = EntryEditor(
            LiabilityLine.KIND, Res.string.liabilities_help, Res.string.liabilities_add,
            Res.string.liability_dialog_title, Res.string.liabilities_save, Res.string.liabilities_invalid,
        )
        saveThroughTheDialog(
            editor,
            mapOf(0 to "UI entry loan", 1 to "9000", 2 to "4", 3 to "2024-01-01", 4 to "2029-01-01", 5 to "150"),
            listOf("9000", "4", "2024-01-01", "2029-01-01", "150"),
            1 to "8000",
        )
    }

    @Test
    fun goalDialogSavesAndChangesAnEntry() {
        openNetWorth()
        val editor = EntryEditor(
            GoalLine.KIND, Res.string.goals_help, Res.string.goals_add,
            Res.string.goal_dialog_title, Res.string.goals_save, Res.string.goals_invalid,
        )
        saveThroughTheDialog(
            editor,
            mapOf(0 to "UI entry fund", 1 to "900000", 2 to "2040-01-01"),
            listOf("900000", "2040-01-01", "NET_WORTH"),
            1 to "800000",
        )
    }

    @Test
    fun netWorthFireCardOpensTheFireScreen() {
        openNetWorth()
        tap(waitForScrolling(By.text(str(Res.string.fire_card_title)), "FIRE card not on Net worth"))
        waitText(str(Res.string.fire_investable))
        // The app-bar title of the FIRE route.
        waitText(str(Res.string.fire_title))
    }

    @Test
    fun moreTabReachesTheTaxOverview() {
        ensureOnOverview()
        openFromMore(Res.string.tax_title)
        // The disclaimer is one line that expands on a tap: collapsed first.
        val shortLine = waitText(str(Res.string.tax_disclaimer_short))
        assertNull("the tax disclaimer opened expanded", device.findObject(By.text(str(Res.string.tax_disclaimer))))
        tap(shortLine)
        waitText(str(Res.string.tax_disclaimer))
        // The year table or the no-sales hint, once the core answered.
        waitAny(str(Res.string.tax_gains), str(Res.string.tax_empty))
    }

    @Test
    fun settingsOfferTheWrapUpSummaryModel() {
        ensureOnOverview()
        openFromMore(Res.string.settings)
        tap(waitForScrolling(By.text(str(Res.string.llm_title)), "expected the AI category"))
        listOf(Res.string.llm_off, Res.string.llm_local, Res.string.llm_anthropic).forEach {
            waitForScrolling(By.text(str(it)), "expected the summary option '${str(it)}'")
        }
    }

    /** The keyboard's window on the screen, null while it is closed. */
    private fun keyboardBounds(): Rect? = InstrumentationRegistry.getInstrumentation().uiAutomation.windows
        .firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        ?.let { window -> Rect().also(window::getBoundsInScreen) }
        ?.takeIf { it.height() > 0 }

    private fun waitForKeyboard(): Rect? {
        val end = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < end) {
            keyboardBounds()?.let { return it }
            sleep(200)
        }
        return null
    }

    /** The [field] and the screen's title are on the screen, clear of the keyboard. */
    private fun assertAboveKeyboard(field: BySelector, turned: String) {
        assumeTrue("no on-screen keyboard in $turned", waitForKeyboard() != null)
        // The keyboard slides in: judge where things came to rest.
        sleep(1_000)
        val keyboard = keyboardBounds()!!
        val shown = waitFor(field, "the field is gone in $turned").visibleBounds
        assertTrue("$turned: field $shown, keyboard $keyboard", shown.height() > 0 && shown.bottom <= keyboard.top)
        val title = waitText(str(Res.string.assistant_title)).visibleBounds
        assertTrue("$turned: title $title is off the screen", title.height() > 0 && title.top >= 0)
    }

    @Test
    fun assistantFieldStaysAboveTheKeyboardInBothOrientations() {
        val provider = ServicePrefs.llmProvider
        // The address and the model are kept per provider: read the local one's.
        ServicePrefs.llmProvider = LlmSummary.Provider.LOCAL
        val (url, model) = ServicePrefs.llmBaseUrl to ServicePrefs.llmModel
        val consent = UiPrefs.assistantConsentHost.orEmpty()
        val field = By.clazz(EDIT_TEXT)
        try {
            ServicePrefs.llmBaseUrl = "http://10.0.2.2:9/v1"
            ServicePrefs.llmModel = "none"
            UiPrefs.setAssistantConsentHost(assistantAgreement("10.0.2.2"))
            ensureOnOverview()
            openFromMore(Res.string.assistant_title)
            tap(waitFor(field, "no question field"))
            assertAboveKeyboard(field, "portrait")
            device.setOrientationLandscape()
            sleep(2_000)
            assertAboveKeyboard(field, "landscape")
        } finally {
            device.setOrientationNatural()
            UiPrefs.setAssistantConsentHost(consent)
            ServicePrefs.llmBaseUrl = url
            ServicePrefs.llmModel = model
            ServicePrefs.llmProvider = provider
        }
    }

    @Test
    fun settingsOfferTheDisplayCurrency() {
        ensureOnOverview()
        openFromMore(Res.string.settings)
        tap(waitText(str(Res.string.settings_display_privacy)))
        waitText(str(Res.string.display_currency_title))
        listOf("EUR", "USD", "CHF", "GBP").forEach { waitText(it) }
    }

    @Test
    fun settingsReachTheAlerts() {
        ensureOnOverview()
        openFromMore(Res.string.settings)
        tap(waitText(str(Res.string.settings_page_notifications)))
        waitText(str(Res.string.alerts_section))
    }

    /** The sheet hides itself on Back: left like that it is invisible and swallows the next taps. */
    @Test
    fun backFromAGuideShowsTheGuideListAgain() {
        ensureOnOverview()
        openFromMore(Res.string.history)
        tap(waitText(str(Res.string.guides_title)))
        tap(waitText("BlockPit"))
        waitText(str(Res.string.guide_steps))
        // A back press while the sheet still opens would be a different case.
        sleep(800)
        device.pressBack()
        // A source further down the list: the page behind the sheet has no such text.
        waitText("Kraken", 10_000)
        sleep(800)
        device.pressBack()
        assertTrue("the sheet stayed", device.wait(Until.gone(By.text("Kraken")), 10_000))
        tap(waitText(str(Res.string.tab_holdings)))
        waitText(str(Res.string.holdings_tab_watchlist), 10_000)
    }

    @Test
    fun backEndsASelectionOfFilesBeforeItLeavesThePage() {
        ensureOnOverview()
        openHistoryDialog()
        waitFor(By.textContains("2026-01-15-12-00-00.csv"), "history row not found").longClick()
        val selection = By.desc(str(Res.string.history_selection_end))
        waitFor(selection, "a long press selects no file")
        device.pressBack()
        assertTrue("Back kept the selection", device.wait(Until.gone(selection), 10_000))
        waitFor(By.textContains("2026-01-15-12-00-00.csv"), "Back left the page with the selection")
        device.pressBack()
        waitForScrolling(By.text(str(Res.string.settings)), "More not shown after the second Back")
    }

    @Test
    fun cashFlowKeepsItsYearOverAnotherTabAndBackClosesItFirst() {
        ensureOnOverview()
        openHistoryDialog()
        tap(waitForScrolling(By.textContains(BANK_FILE), "bank file not listed"))
        val deadline = System.currentTimeMillis() + 180_000
        while (CoreService.query("FLOWS").none { it.startsWith("FM;2025-03;") }) {
            assertTrue("the bank file was not read - screen had: ${visibleTexts()}", System.currentTimeMillis() < deadline)
            sleep(500)
        }
        waitTextGone(str(Res.string.parsing_text), 180_000)
        // The import moves to the Overview: only then open the page.
        waitText(str(Res.string.tab_more))
        openFromMore(Res.string.flows_title)
        tap(waitText(str(Res.string.flows_years)))
        val openYear = runBlocking { getString(Res.string.flows_open_year, "2025") }
        val openedYear = runBlocking { getString(Res.string.flows_back_years, 2025) }
        tap(waitForScrolling(By.text(openYear), "no way into the year"))
        waitForScrolling(By.text(openedYear), "the year did not open")

        tap(waitText(str(Res.string.tab_activity)))
        waitTextGone(openedYear, 10_000)
        tap(waitText(str(Res.string.tab_more)))
        waitForScrolling(By.text(openedYear), "Cash flow forgot the opened year")

        device.pressBack()
        waitTextGone(openedYear, 10_000)
        waitForScrolling(By.text(openYear), "Back left the page with the year")
        device.pressBack()
        waitForScrolling(By.text(str(Res.string.settings)), "More not shown after the second Back")
    }

    @Test
    fun theBellOfAPositionSetsAnAlertOnIt() {
        // The bell asks for the permission first: its system dialog is not the subject here.
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(target.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        ensureOnOverview()
        parseTestUpload()
        fun alerts() = CoreService.sheetLines(PriceAlertLine.KIND).map(LiabilityLine::splitLine)
        val before = alerts().map { it[1] }
        // Not the first held one: that is what a dialog without the position would offer.
        val symbol = CoreService.heldAlertSymbols().last()
        assertTrue("one held position only", CoreService.heldAlertSymbols().size > 1)
        try {
            tap(waitText(str(Res.string.tab_holdings)))
            waitForScrolling(By.text(symbol), "'$symbol' is not in Holdings")
            // The rows move while prices come in.
            tapSettled(symbol)
            tap(waitFor(By.desc(str(Res.string.alerts_add_for_position)), "no bell on the position"))
            waitText(str(Res.string.alerts_dialog_title))
            // The position stands in the first field, the threshold is the last.
            waitFor(By.clazz(EDIT_TEXT).text(symbol), "the dialog does not name the position")
            device.findObjects(By.clazz(EDIT_TEXT)).maxByOrNull { it.visibleBounds.top }!!.text = "987654"
            device.waitForIdle()
            tapSettled(str(Res.string.alerts_save))
            waitTextGone(str(Res.string.alerts_save), 30_000)
            val added = alerts().filter { it[1] !in before }
            assertEquals("alerts added: $added", listOf(symbol), added.map { it[2] })
        } finally {
            alerts().filter { it[1] !in before }.forEach { CoreService.sheetDeleteEntry(PriceAlertLine.KIND + it[1]) }
        }
    }

    @Test
    fun aManualRowOpensItsOwnEntry() {
        ensureOnOverview()
        parseTestUpload()
        // The one asked for is neither the newest nor the first.
        val shops = listOf("UI own row A", "UI own row B", "UI own row C")
        val ids = shops.indices.map { "ui-own-$it" }
        shops.forEachIndexed { i, shop ->
            assertTrue(CoreService.manualUpsert("T;${ids[i]};2026-01-0${9 - i}T10:00:00;SPEND;$shop;1;1;-"))
        }
        try {
            tap(waitText(str(Res.string.tab_activity)))
            waitFor(By.clazz(EDIT_TEXT), "transaction search field").text = shops[1]
            tap(waitFor(transactionRow(shops[1]), "the manual row is not listed", 30_000))
            tap(waitForScrolling(By.text(str(Res.string.tx_edit_manual)), "no way to edit the manual row"))
            waitText(str(Res.string.manual_dialog_title))
            waitFor(By.clazz(EDIT_TEXT).text(shops[1]), "the dialog shows another entry")
        } finally {
            ids.forEach { CoreService.manualDelete(it) }
        }
    }

    @Test
    fun moreTabReachesAboutAndBack() {
        ensureOnOverview()
        openFromMore(Res.string.about_us)
        waitText(str(Res.string.about_developer))
        device.pressBack()
        waitForScrolling(By.text(str(Res.string.settings)), "More not shown after back")
    }

    @Test
    fun alertNotificationTapOpensTheApp() {
        ensureOnOverview()
        if (Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(target.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        }
        val sent = Notifier.sendAlertNotifications(target, listOf("FIRED;PRICE;ui-tap;BTC;ABOVE;60000;65432.1"))
        assertEquals("the alert was not posted", 1, sent)
        try {
            device.pressHome()
            device.openNotification()
            val title = runBlocking { getString(Res.string.alert_price_title, "BTC") }
            val notification = device.wait(Until.findObject(By.text(title)), TIMEOUT_MS)
            assertNotNull("no '$title' notification in the shade", notification)
            notification.click()
            // The tap launches the app; it lands on a screen with the tab bar.
            assertTrue(
                "the app did not come to the front",
                device.wait(Until.hasObject(By.pkg(target.packageName).depth(0)), TIMEOUT_MS),
            )
            waitText(str(Res.string.tab_more))
        } finally {
            NotificationManagerCompat.from(target).cancelAll()
        }
    }

    @Test
    fun loginScreenStructure() {
        // First run only: after the login-skip the flag is set and this path
        // is never shown again. Skip the assertions when already past it.
        waitAny(str(Res.string.use_app_without_login), str(Res.string.tab_more))
        if (device.findObject(By.text(str(Res.string.login))) == null) {
            return
        }
        waitText(str(Res.string.login))
        waitText(str(Res.string.signup))
    }

    @Test
    fun revisitingTheParseScreenAttachesToTheSameHistoryPass() {
        val logFile = File(target.filesDir, "log/CDCsvParser.log")

        ensureOnOverview()
        // Parse the 8-coin upload.
        openHistoryDialog()
        tap(
            waitFor(
                By.textContains("2026-02-10-09-00-00.csv"),
                "second history row not found",
            ),
        )
        waitFor(By.desc(str(Res.string.chart_options)), "parse overview not posted", 180_000)
        waitTextGone(str(Res.string.parsing_text), 180_000)

        // Let the history pass start and run a bit, then LEAVE the screen
        // (the pass keeps running in its process scope) and return: the
        // returning visit must ATTACH to the live pass, not start a second
        // one (the old view-scoped launches both kept running —
        // the provider pass has no suspension points — and both wrote the
        // same counter, which is what the markers below would expose).
        sleep(2_000)
        // The time AFTER this pass is guaranteed to have started — any
        // other test's pass line lands before it (its symbols never match
        // this file's, so a still-live one was superseded, not completed,
        // by this pass start).
        val logStart = logNow()
        tap(waitText(str(Res.string.tab_activity)))
        // The transactions screen is up.
        waitFor(transactionRow("UI Pass Wallet"), "no 'UI Pass Wallet' row")
        sleep(3_000)
        device.pressBack()
        waitFor(By.desc(str(Res.string.chart_options)), "chart panel not posted")

        // The app log is the ground truth for the pass bookkeeping; the
        // writer thread is slightly lagging, so poll (429-cooldown budget).
        val deadline = System.currentTimeMillis() + 180_000
        var lines: List<String> = emptyList()
        while (System.currentTimeMillis() < deadline) {
            lines = logLinesSince(logFile, logStart)
            if (lines.any { it.contains(HISTORY_PASS_COMPLETE_MARKER) }) break
            sleep(2_000)
        }
        assertTrue(
            "history pass never completed; log tail: ${lines.takeLast(15)}",
            lines.any { it.contains(HISTORY_PASS_COMPLETE_MARKER) },
        )
        assertEquals(
            "expected exactly ONE pass for the whole exercise (the return " +
                "visit must attach, not start a second pass)",
            1,
            lines.count { it.contains(HISTORY_PASS_COMPLETE_MARKER) },
        )
        // No symbol was fetched twice: a second (duplicate) pass would add
        // a second "History for X:" line per symbol it re-fetched.
        lines.filter { it.contains("History for ") }
            .groupBy { it.substringAfter("History for ").substringBefore(':') }
            .forEach { (symbol, perSymbol) ->
                assertTrue(
                    "symbol $symbol fetched ${perSymbol.size} times: $perSymbol",
                    perSymbol.size <= 1,
                )
            }
    }

    /**
     * Hammer the chart panel's controls (series chips, range chips, the
     * interval menu) in a fast, alternating order (the reported
     * phone-crash interaction) and assert the app is still alive with the
     * chart panel intact. Will not reproduce the data/OS-specific phone
     * crash itself, but catches any regression of the same SHAPE - an
     * exception thrown during a series/interval/range state swap (stale
     * highlight carried across a `data =` swap etc.) - in CI.
     */
    @Test
    fun rapidChartChipSwitchingKeepsTheAppAlive() {
        ensureOnOverview()
        parseTestUpload()
        val series = listOf(
            str(Res.string.invested_label),
            str(Res.string.series_portfolio_value),
            str(Res.string.profit_loss),
            str(Res.string.series_bonus),
        )
        val frames = listOf(
            str(Res.string.timeframe_week),
            str(Res.string.timeframe_month),
            str(Res.string.timeframe_quarter),
            str(Res.string.timeframe_year),
        )
        val ranges = listOf(
            str(Res.string.range_one_week),
            str(Res.string.range_one_month),
            str(Res.string.range_three_months),
            str(Res.string.range_ytd),
            str(Res.string.range_one_year),
            str(Res.string.range_all),
        )
        // The interval chip reads "Interval: <frame>": match its prefix.
        val intervalPrefix = str(Res.string.chart_interval).substringBefore("%")
        var clicks = 0
        // 36 iterations: three controls in round-robin, cycling all four
        // entries of each -> every entry hit at least 3 times, and the
        // control changes every tap (the data swaps on most of them).
        // A stale UiObject2 (chip recreated by a recomposition) just
        // misses that one click - the next iteration replaces it.
        // Series and interval sit in the options sheet, the range row under
        // the chart: the sheet opens and closes around every range tap.
        for (i in 0 until 36) {
            when (i % 3) {
                0 -> {
                    openChartOptions()
                    device.findObject(By.text(series[i % series.size]))?.let {
                        it.click()
                        clicks++
                    }
                }
                1 -> device.findObject(By.textStartsWith(intervalPrefix))?.let { chip ->
                    chip.click()
                    device.wait(Until.findObject(By.text(frames[i % frames.size])), 2_000)?.let {
                        it.click()
                        clicks++
                    } ?: device.pressBack()
                }
                else -> {
                    closeChartOptions()
                    device.findObject(By.text(ranges[i % ranges.size]))?.let {
                        it.click()
                        clicks++
                    }
                }
            }
        }
        assertTrue("too few taps landed ($clicks) - chips not found", clicks >= 12)
        closeChartOptions()
        // The app survived: the activity is resumable and the chart panel
        // (title + its controls) is still there.
        waitFor(By.desc(str(Res.string.chart_options)), "chart panel not posted")
        // Settle: the very last tap of the routine just swapped the chart
        // state - counting from a mid-recomposition snapshot is a race.
        sleep(500)
        // The overview is one vertical scroll whose offset survives across
        // the tests of one session: an earlier test's scroll-down can leave
        // the panel's rows partly above the screen, where a swipe on their
        // band is a no-op. Drag back to the top first (harmless no-op when
        // already at the top).
        val screen = screenBounds() ?: return
        repeat(2) {
            // Fixed band (all CI/local AVDs are 1080x2400-class): a long
            // vertical drag well inside the screen.
            device.swipe(screen[2] / 2, 400, screen[2] / 2, 2000, 40)
            sleep(300)
        }
        // Every preset of the range row (one segmented row, in view
        // without scrolling); the interval chip is one control.
        val fixedChips = ranges.count { device.findObject(By.text(it)) != null }
        assertEquals("range row incomplete after rapid switching", ranges.size, fixedChips)
        openChartOptions()
        assertTrue(
            "interval chip missing after rapid switching",
            device.findObject(By.textStartsWith(intervalPrefix)) != null,
        )
        // The series row scrolls horizontally: on narrow screens the
        // later chips sit beyond the viewport, where Compose keeps them out
        // of the a11y window hierarchy. Count them over the UNION of the row
        // at rest and the row scrolled to the end, incl. the Σ chip (matched
        // via its content-description, not its glyph).
        val seriesSelectors: List<BySelector> =
            series.map { By.text(it) as BySelector } +
                (By.desc(str(Res.string.chart_cumulative_spent_cd)) as BySelector)
        val atRest = seriesSelectors.map { device.findObject(it) != null }
        swipeSeriesRowToLeft()
        val scrolled = seriesSelectors.map { device.findObject(it) != null }
        val union = atRest.zip(scrolled).count { pair -> pair.first || pair.second }
        assertEquals(
            "series chips missing after rapid switching",
            seriesSelectors.size,
            union,
        )
        closeChartOptions()
    }

    /**
     * The wallet scope row under the chart panel: the aggregate chip plus
     * one chip per ledger currency. Selecting a wallet keeps the panel up
     * (single wallet line mode) and the total chip restores the aggregate
     * view. The assertions stay text-only: the chart itself is a canvas -
     * the per-wallet trajectory VALUES are verified by the device smoke on
     * the real export against the asset screen.
     */
    @Test
    fun chartWalletScopeRowSwitchesAndRestores() {
        ensureOnOverview()
        parseTestUpload()
        // The scope row sits in the chart options sheet.
        openChartOptions()
        waitForScrolling(
            By.text(str(Res.string.chart_wallet_total)),
            "wallet scope row not visible",
        )
        // The fixture's wallet chips: the deposit row books an ETH wallet
        // and the trade row a BTC one (that trade's 50 EUR cost settles in
        // the inner fiat wallet, which the core keeps OUT of the per-wallet
        // series).
        tap(waitForScrolling(By.text("ETH"), "ETH wallet chip not visible"))
        sleep(500)
        closeChartOptions()
        waitForScrolling(
            By.desc(str(Res.string.chart_options)),
            "chart panel gone in wallet mode",
        )
        // Back to the aggregate view via the total chip.
        openChartOptions()
        tap(
            waitForScrolling(
                By.text(str(Res.string.chart_wallet_total)),
                "total chip not visible in wallet mode",
            ),
        )
        sleep(500)
        closeChartOptions()
        waitForScrolling(
            By.desc(str(Res.string.chart_options)),
            "chart panel gone after restore",
        )
        openChartOptions()
        waitForScrolling(
            By.text(str(Res.string.chart_wallet_total)),
            "wallet scope row gone after restore",
        )
        closeChartOptions()
    }

    /**
     * A CSV no parser knows, picked through the system picker: the mapping
     * editor opens with the core's preview; cancelling leaves no history
     * entry behind; a second pick imports it as a mapped file; a later file
     * with the same header imports through the saved profile, no editor.
     */
    @Test
    fun unknownCsvOpensTheMappingEditorAndImports() {
        // MediaStore.Downloads (the picker's Downloads root) is API 29+.
        assumeTrue(Build.VERSION.SDK_INT >= 29)
        val stamp = System.currentTimeMillis()
        val name = "ui-mapped-$stamp.csv"
        val header = "\"Date\",\"Type\",\"Asset\",\"Quantity\",\"EUR Amount\",\"Fee\",\"Description\",\"TxID\"\n"
        val download = writeDownload(
            name,
            header +
                "\"2025-02-01 10:00:00\",\"Deposit\",\"EUR\",\"\",\"500.00\",\"\",\"UI mapped deposit\",\"UIM1\"\n" +
                "\"2025-02-02 11:00:00\",\"Buy\",\"BTC\",\"0.005\",\"250.00\",\"1.25\",\"UI mapped buy\",\"UIM2\"\n",
        )
        val nextName = "ui-mapped-next-$stamp.csv"
        val next = writeDownload(
            nextName,
            header + "\"2025-03-01 09:00:00\",\"Buy\",\"BTC\",\"0.001\",\"60.00\",\"0.30\",\"UI mapped rebuy\",\"UIM3\"\n",
        )
        try {
            ensureOnOverview()
            val before = historyCsvs()

            pickDownload(name)
            waitText(str(Res.string.mapping_title), 30_000)
            // The core's preview line: the guess mapped the columns.
            waitForScrolling(
                By.textStartsWith(str(Res.string.mapping_preview_summary).substringBefore("%1")),
                "mapping preview not shown",
            )
            tap(waitFor(By.desc(str(Res.string.cancel)), "mapping close button"))
            waitTextGone(str(Res.string.mapping_title), 10_000)
            assertEquals("a cancelled pick stays in the history", before, historyCsvs())

            pickDownload(name)
            waitText(str(Res.string.mapping_title), 30_000)
            tap(waitFor(By.text(str(Res.string.mapping_import)).enabled(true), "import button not enabled"))
            waitTextGone(str(Res.string.mapping_title), 10_000)
            assertEquals("the mapped pick is one new history entry", before.size + 1, historyCsvs().size)
            waitTextGone(str(Res.string.parsing_text), 180_000)
            tap(waitText(str(Res.string.tab_activity)))
            // Other models may list newer rows first: search for the file's own text.
            waitFor(By.clazz(EDIT_TEXT), "transaction search field").text = "UI mapped buy"
            waitFor(transactionRow("UI mapped buy"), "mapped row not listed", 30_000)

            // The same header again: the saved profile reads it, the editor stays closed.
            tap(waitText(str(Res.string.tab_overview)))
            ensureOnOverview()
            pickDownload(nextName)
            assertNull(
                "the saved profile should read a file with the same header",
                device.wait(Until.findObject(By.text(str(Res.string.mapping_title))), 5_000),
            )
            waitTextGone(str(Res.string.parsing_text), 180_000)
            assertEquals("the re-import is one more history entry", before.size + 2, historyCsvs().size)
            tap(waitText(str(Res.string.tab_activity)))
            waitFor(By.clazz(EDIT_TEXT), "transaction search field").text = "UI mapped rebuy"
            waitFor(transactionRow("UI mapped rebuy"), "re-imported row not listed", 30_000)
        } finally {
            target.contentResolver.delete(download, null, null)
            target.contentResolver.delete(next, null, null)
        }
    }

    private fun historyCsvs(): Set<String> =
        target.filesDir.listFiles { f -> f.name.endsWith(".csv") }.orEmpty().mapTo(HashSet()) { it.name }

    private fun writeDownload(name: String, text: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
        }
        val uri = target.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        assertNotNull("Downloads insert refused", uri)
        target.contentResolver.openOutputStream(uri!!)!!.use { it.write(text.toByteArray()) }
        return uri
    }

    /** The app-bar upload action, then [name] in the system picker (its Downloads root if not listed first). */
    private fun pickDownload(name: String) {
        tap(waitFor(By.desc(str(Res.string.upload_file)), "upload action not visible"))
        val row = device.wait(Until.findObject(By.text(name)), 8_000) ?: run {
            tap(waitFor(By.desc("Show roots"), "picker roots button"))
            tap(waitFor(By.text(Pattern.compile("Downloads?")), "picker Downloads root"))
            waitFor(By.text(name), "picked file not listed", 15_000)
        }
        tap(row)
    }

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val EDIT_TEXT = "android.widget.EditText"

        const val BANK_FILE = "2026-02-20-07-00-00.csv"
        const val BANK_HEADER =
            "\"Buchungsdatum\";\"Partnername\";\"Partner IBAN\";\"BIC/SWIFT\";\"Partner Kontonummer\";\"Bankleitzahl\";\"Betrag\";" +
                "\"Währung\";\"Buchungs-Details\";\"Buchungsreferenz\";\"Notiz\";\"Valutadatum\";\"Virtuelle Kartennummer\";" +
                "\"Bezahlt mit\";\"App\";\"Zahlungsreferenz\";\"Mandats ID\";\"Creditor ID\";\"Eigener Kontoname\";\"Eigene IBAN\";" +
                "\"Empfänger-Überprüfung\";\"Diese IBAN ist registriert auf\"\n"

        /** Pixels two neighbours may overlap by (a button's touch target is larger than its look). */
        const val SLOP = 40
    }
}
