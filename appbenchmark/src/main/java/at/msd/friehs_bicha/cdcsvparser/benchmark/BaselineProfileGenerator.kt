package at.msd.friehs_bicha.cdcsvparser.benchmark

import android.content.Context
import android.content.res.Configuration
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import at.msd.friehs_bicha.cdcsvparser.R
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/**
 * Baseline Profile journeys (four routes, run on the device budget):
 * 1. cold start to the overview (also marked as startup profile),
 * 2. the import route (More -> History -> the seeded upload),
 * 3. the tab-switch route through all four tabs and the net-worth screen,
 * 4. the wallet-scope route (per-wallet chart scope on the overview).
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
 * UI strings are resolved from the app package's resources (with the
 * app's per-app German locale forced) because the embedded app R IDs
 * point at the app resource table, not this test APK's table.
 */
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /**
     * Resolves an app R string ID against the APP package's resources.
     * The app classes embedded in this test APK carry R IDs baked
     * against the app table, so they only resolve there; the config
     * forces the per-app German locale the generation device runs.
     */
    private fun str(id: Int): String {
        val config = Configuration().apply { setLocale(Locale.GERMAN) }
        val appContext = InstrumentationRegistry.getInstrumentation().context
            .createPackageContext(APP_PACKAGE, 0) // resources only - no code
        return appContext.createConfigurationContext(config).getString(id)
    }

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
            listOf(R.string.tab_holdings, R.string.tab_activity, R.string.tab_more, R.string.tab_overview)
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
            if (device.findObject(By.text(str(R.string.tab_more))) != null) {
                device.waitForIdle()
                return
            }
            val skip = device.findObject(By.text(str(R.string.use_app_without_login)))
            if (skip != null) skip.click()
            sleep(device, 750)
        }
        throw IllegalStateException("main screen did not appear within ${timeoutMs} ms")
    }

    /**
     * Taps a bottom-bar tab. The open tab's label also shows as the
     * app-bar title, so the lowest match is the bar item.
     */
    private fun openTab(device: UiDevice, label: Int) {
        val text = str(label)
        device.wait(Until.findObject(By.text(text)), 30_000)
            ?: throw IllegalStateException("tab '$text' not visible")
        device.findObjects(By.text(text)).maxBy { it.visibleBounds.top }.click()
        device.waitForIdle()
    }

    /** Imports the seed when the overview shows no posted model yet. */
    private fun ensureModel(device: UiDevice) {
        if (device.wait(Until.findObject(By.text(str(R.string.overview_charts))), 30_000) == null) {
            importSeed(device)
        }
    }

    /**
     * More -> History -> seeded upload row -> posted overview. The
     * overview only posts once the (optional) price fetch settles, so
     * the final wait carries the documented worst-case budget.
     */
    private fun importSeed(device: UiDevice) {
        openTab(device, R.string.tab_more)
        val history: UiObject2 = device.wait(Until.findObject(By.text(str(R.string.history))), 30_000)
            ?: throw IllegalStateException("history entry not visible on the More tab")
        history.click()

        val row: UiObject2 = device.wait(
            Until.findObject(By.textContains(SEED_FILE_NAME)),
            60_000,
        ) ?: throw IllegalStateException("seeded upload row not visible in history dialog")
        row.click()

        device.wait(
            Until.findObject(By.text(str(R.string.overview_charts))),
            PARSE_POST_TIMEOUT_MS,
        ) ?: throw IllegalStateException("parse overview did not post")
        device.waitForIdle()
    }

    /** The hero card (titled net worth, or tracked assets on an empty sheet) opens the net-worth screen. */
    private fun openNetWorth(device: UiDevice) {
        val hero = device.wait(
            Until.findObject(By.text(str(R.string.networth_title))),
            5_000,
        ) ?: device.wait(Until.findObject(By.text(str(R.string.networth_row_tracked))), 20_000)
            ?: throw IllegalStateException("hero card not visible on the overview")
        hero.click()
        device.waitForIdle()
    }

    /**
     * The wallet-detail surface: the per-wallet chart scope row under
     * the overview chart. The fixture's deposit row books an ETH wallet,
     * so the ETH chip is present once the row has posted. If the row
     * cannot be reached within its budget, the route degrades to the
     * overview instead of failing the whole collection.
     */
    private fun openWalletScope(device: UiDevice) {
        val w = device.displayWidth
        val h = device.displayHeight
        var scopeRow: UiObject2? = null
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline) {
            scopeRow = device.findObject(By.text(str(R.string.chart_wallet_total)))
            if (scopeRow != null) break
            device.swipe(w / 2, (h * 0.6).toInt(), w / 2, (h * 0.25).toInt(), 12)
            sleep(device, 500)
        }
        if (scopeRow == null) return

        val walletChip: UiObject2? = device.wait(
            Until.findObject(By.text(WALLET_CHIP_SYMBOL)),
            20_000,
        )
        if (walletChip != null) {
            walletChip.click()
            device.waitForIdle()
        }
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
