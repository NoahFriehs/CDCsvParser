package at.msd.friehs_bicha.cdcsvparser.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.junit.Rule
import org.junit.Test

/**
 * Baseline Profile journeys (four routes, run on the device budget):
 * 1. cold start to the overview (also marked as startup profile),
 * 2. the import route (More -> History -> the seeded upload),
 * 3. the tab-switch route through all four tabs and the net-worth screen,
 * 4. the wallet-scope route (chart options sheet, one wallet's chart).
 * Routes 3 and 4 import first when no model is loaded yet, so they do
 * not depend on the run order.
 *
 * Seeding is done by the host before the run (run-as on the debug app):
 * the fixture CSV lands in the app's filesDir, which the history dialog
 * lists. The core detects BlockPit from the header. The test process
 * runs under its own uid (this is a com.android.test module, not a
 * uid-shared androidTest), so it cannot touch the app's data dir -
 * that is why no test code writes into it.
 *
 * The journeys match the German texts as literals (the lane sets the
 * app's locale to German): the in-app texts are Compose resources, which
 * a separate test APK cannot look up by id.
 */
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun coldStartToMain() {
        rule.collect(APP_PACKAGE, maxIterations = 10, includeInStartupProfile = true) {
            startActivityAndWait()
            landOnMain(device)
        }
    }

    @Test
    fun importRoute() {
        rule.collect(APP_PACKAGE, maxIterations = 10) {
            startActivityAndWait()
            landOnMain(device)
            importSeed(device)
        }
    }

    @Test
    fun tabSwitchRoute() {
        rule.collect(APP_PACKAGE, maxIterations = 10) {
            startActivityAndWait()
            landOnMain(device)
            ensureModel(device)
            listOf(TAB_HOLDINGS, TAB_ACTIVITY, TAB_MORE, TAB_OVERVIEW)
                .forEach { openTab(device, it) }
            openNetWorth(device)
            device.pressBack()
            device.waitForIdle()
        }
    }

    @Test
    fun walletScopeRoute() {
        rule.collect(APP_PACKAGE, maxIterations = 10) {
            startActivityAndWait()
            landOnMain(device)
            ensureModel(device)
            openWalletScope(device)
        }
    }

    /**
     * Waits through splash (and the signed-out login screen, skipped
     * when present) until the bottom bar is on screen and at rest.
     */
    private fun landOnMain(device: UiDevice, timeoutMs: Long = 90_000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (device.findObject(By.text(TAB_MORE)) != null) {
                device.waitForIdle()
                return
            }
            val skip = device.findObject(By.text(SKIP_LOGIN))
            if (skip != null) skip.click()
            sleep(device, 750)
        }
        throw IllegalStateException("main screen did not appear within ${timeoutMs} ms")
    }

    /**
     * Taps a bottom-bar tab. The open tab's label also shows as the
     * app-bar title, so the lowest match is the bar item.
     */
    private fun openTab(device: UiDevice, text: String) {
        device.wait(Until.findObject(By.text(text)), 30_000)
            ?: throw IllegalStateException("tab '$text' not visible")
        device.findObjects(By.text(text)).maxBy { it.visibleBounds.top }.click()
        device.waitForIdle()
    }

    /** Imports the seed when the overview shows no posted model yet. */
    private fun ensureModel(device: UiDevice) {
        if (device.wait(Until.findObject(By.desc(CHART_OPTIONS)), 30_000) == null) {
            importSeed(device)
        }
    }

    /**
     * More -> History -> seeded upload row -> posted overview. The
     * overview only posts once the (optional) price fetch settles, so
     * the final wait carries the documented worst-case budget.
     */
    private fun importSeed(device: UiDevice) {
        openTab(device, TAB_MORE)
        val history: UiObject2 = device.wait(Until.findObject(By.text(HISTORY)), 30_000)
            ?: throw IllegalStateException("history entry not visible on the More tab")
        history.click()

        val row: UiObject2 = device.wait(
            Until.findObject(By.textContains(SEED_FILE_NAME)),
            60_000,
        ) ?: throw IllegalStateException("seeded upload row not visible in history dialog")
        row.click()

        device.wait(
            Until.findObject(By.desc(CHART_OPTIONS)),
            PARSE_POST_TIMEOUT_MS,
        ) ?: throw IllegalStateException("parse overview did not post")
        device.waitForIdle()
    }

    /** The hero card (titled net worth, or tracked assets on an empty sheet) opens the net-worth screen. */
    private fun openNetWorth(device: UiDevice) {
        val hero = device.wait(
            Until.findObject(By.text(NET_WORTH)),
            5_000,
        ) ?: device.wait(Until.findObject(By.text(TRACKED_ASSETS)), 20_000)
            ?: throw IllegalStateException("hero card not visible on the overview")
        hero.click()
        device.waitForIdle()
    }

    /**
     * The per-wallet chart: options sheet -> the ETH chip (the fixture's
     * deposit books that wallet) -> back to the chart, which redraws.
     */
    private fun openWalletScope(device: UiDevice) {
        val options = device.wait(Until.findObject(By.desc(CHART_OPTIONS)), 30_000)
            ?: throw IllegalStateException("chart options button not visible on the overview")
        options.click()
        device.wait(Until.findObject(By.text(SHEET_SERIES)), 20_000)
            ?: throw IllegalStateException("chart options sheet did not open")
        device.waitForIdle()

        // The wallet chips are the sheet's last row, below the fold when it opens half.
        val x = device.displayWidth / 2
        val h = device.displayHeight
        val deadline = System.currentTimeMillis() + 60_000
        var chip = device.findObject(By.text(WALLET_CHIP_SYMBOL))
        while (chip == null && System.currentTimeMillis() < deadline) {
            device.swipe(x, (h * 0.8).toInt(), x, (h * 0.4).toInt(), 12)
            sleep(device, 500)
            chip = device.findObject(By.text(WALLET_CHIP_SYMBOL))
        }
        checkNotNull(chip) { "wallet chip '$WALLET_CHIP_SYMBOL' not in the chart options" }.click()
        device.waitForIdle()
        device.pressBack()
        device.waitForIdle()
    }

    /** Condition-based sleep (UiAutomator has no raw wait). */
    private fun sleep(device: UiDevice, millis: Long) {
        device.wait(Until.findObject(By.text(SLEEP_MARKER_UNUSED)), millis)
    }

    private companion object {
        const val APP_PACKAGE = "at.msd.friehs_bicha.cdcsvparser"
        const val SLEEP_MARKER_UNUSED = "sleep_marker_unused"
        const val PARSE_POST_TIMEOUT_MS = 180_000L
        const val WALLET_CHIP_SYMBOL = "ETH"

        // The app's German texts.
        const val TAB_OVERVIEW = "Übersicht"
        const val TAB_HOLDINGS = "Bestände"
        const val TAB_ACTIVITY = "Aktivität"
        const val TAB_MORE = "Mehr"
        const val SKIP_LOGIN = "App ohne Anmeldung verwenden"
        const val HISTORY = "Importierte Dateien"
        const val NET_WORTH = "Nettovermögen"
        const val TRACKED_ASSETS = "Depot & Guthaben"
        const val CHART_OPTIONS = "Optionen"
        const val SHEET_SERIES = "Reihen"

        /**
         * Name of the fixture CSV the host seeds into the app's
         * filesDir before the run (two transactions: a trade that
         * books the BTC wallet and a deposit that books the ETH
         * wallet - without the 8-coin second file, so the optional
         * price fetch of the re-import stays short: 2 symbols).
         */
        const val SEED_FILE_NAME = "2026-01-15-12-00-00.csv"
    }
}
