package at.msd.friehs_bicha.cdcsvparser

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_options
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.use_app_without_login
import at.msd.friehs_bicha.cdcsvparser.ui.activity.StartingActivity
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import java.io.File
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before

/**
 * Shared base for the persistence-across-restart legs.
 *
 * The restart itself is NOT a test action: the connected instrumentation
 * shares ONE process and ONE uid with the app, so any process kill a
 * test can reach either takes the runner down with the app or is refused
 * to the app uid. The process death is orchestrated by the host that
 * runs the lane (root context) BETWEEN a setup leg and its assertion
 * leg, so the sequence a lane drives is:
 *
 *     setup leg runs  ->  host: am force-stop  ->  assertion leg runs
 *
 * Every leg therefore starts from the host's perspective: the app
 * process is DEAD and no launch has happened yet in this run. The setup
 * legs wipe the persisted state of any previous run first (the pristine
 * first-install point), so the legs are independent of test order and of
 * whatever the rest of the suite left behind. The assertion legs must
 * NOT wipe - they are the ones that read back what survived the death.
 * Each leg is its own `am instrument` invocation with a single-method
 * class filter; the app (and its persisted data) survives between two
 * invocations because the lane never uninstalls it except once, at
 * the lane start.
 *
 * Assertions are on settled STRUCTURE only (the posted overview,
 * restored row counts, checked toggle state, log markers) - never on
 * live crypto prices or percentages - so an API rate limit cannot flake
 * these tests. The restart is the proof device: the force-stop kills
 * the whole in-memory world (C++ core, LiveData, the PreferenceHelper
 * cache), so anything the restarted process shows or logs comes from
 * persisted storage only. The restarted fast start does trigger a
 * background price/rebuild pass - the waits below tolerate it still
 * running and never assert on its values.
 *
 * Interaction is pure UiAutomator (no Espresso), for the same reason as
 * the smoke suite.
 */
internal abstract class PersistenceRestartSupport(private val wipesAtStart: Boolean) {

    /** The Kotlin app log (append file; byte offsets split the runs). */
    protected val appLog: File
        get() = File(target.filesDir, "log/CDCsvParser.log")

    /** The C++ core log (append file; the C-side markers land here). */
    protected val coreLog: File
        get() = File(target.filesDir, "log/core.log")

    /** Byte offset of the app log right before this leg launches the app. */
    protected var appLogAtLaunch: Long = 0L
        private set

    /** Byte offset of the core log right before this leg launches the app. */
    protected var coreLogAtLaunch: Long = 0L
        private set

    protected lateinit var scenario: ActivityScenario<StartingActivity>

    protected val target
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    protected val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    protected fun str(res: StringResource) = runBlocking { getString(res) }

    /**
     * Leg precondition + launch. The wipe (setup legs only) deletes the
     * persisted state of any previous run, [beforeLaunch] writes what
     * this leg needs, then the app is launched - for an assertion leg
     * this launch IS the restart under test (the setup leg's process was
     * dead since the host's force-stop).
     */
    @Before
    fun setUp() {
        appLogAtLaunch = logOffset(appLog)
        coreLogAtLaunch = logOffset(coreLog)
        if (wipesAtStart) {
            wipeSessionState()
            seedSettingsBaseline()
        }
        beforeLaunch()
        scenario = ActivityScenario.launch(StartingActivity::class.java)
    }

    @After
    fun tearDown() {
        if (this::scenario.isInitialized) {
            scenario.close()
        }
    }

    /** Setup-leg hook (write the fixture). No-op by default. */
    protected open fun beforeLaunch() {}

    /**
     * Seeds the persisted settings to a known baseline through the app's
     * own settings writer - the SAME code path the UI uses, so it holds
     * in BOTH the in-memory cache (which this process's launch reads) and
     * the store on disk (which the restarted process reads). The wipe
     * alone does not suffice: the app process's DataStore instance may
     * have loaded the pre-wipe file BEFORE the wipe (load races wipe),
     * leaving stale values in memory and no deterministic on-disk state.
     * With the baseline the launch is deterministic (no one-shot sign-in
     * screen, no fast start), and the legs under test start from the
     * same known point regardless of what the rest of the suite left
     * behind.
     */
    private fun seedSettingsBaseline() {
        StartupPrefs.isFirstStart = false
        StartupPrefs.isAppModelSavedLocal = false
        StartupPrefs.isDataLocal = false
        StartupPrefs.fastStartEnabled = false
        // Settle: the DataStore load of this fresh process may still be
        // running (a late load would re-clear the in-memory cache), and
        // the seed's store writes should be underway before the launch.
        sleep(1_000)
    }

    /**
     * The pristine-first-install wipe: the history CSVs (the fixture is
     * re-written right after), the C++ fast-start state dir, the
     * DataStore settings file (the directory spelling has varied across
     * DataStore versions - handle both), and the legacy prefs it
     * migrates from. Runs with the app stopped (the host force-stopped
     * it), so nothing re-flushes a stale value behind our back.
     */
    protected fun wipeSessionState() {
        target.filesDir.listFiles { f -> f.isFile && f.name.endsWith(".csv") }
            ?.forEach { it.delete() }
        File(target.filesDir, "save").deleteRecursively()
        listOf(File(target.filesDir, "datastore"), File(target.filesDir, "dataStore"))
            .filter { it.isDirectory }
            .forEach { dir ->
                dir.listFiles { f -> f.name.startsWith("settings.preferences") }
                    ?.forEach { it.delete() }
            }
        // (the data dir is the parent of filesDir; no androidx.preference
        //  extension needed for the direct file path)
        File(target.filesDir.parentFile, "shared_prefs/settings_prefs.xml")
            .delete()
    }

    // ------------------------------------------------------------------
    // Navigation + wait helpers (pure UiAutomator, house style)
    // ------------------------------------------------------------------

    /** Opens the history dialog, taps the fixture row, waits for the posted overview. */
    protected fun importFixture() {
        openHistoryDialog()
        tap(waitFor(By.textContains(FIXTURE_NAME), "fixture history row not found"))
        waitFor(
            By.desc(str(Res.string.chart_options)),
            "parse overview not posted",
            180_000,
        )
    }

    /** Settings > Data & backup via the More tab from the current screen; waits for the fast-start row. */
    protected fun openSettings() {
        openFromMore(Res.string.settings)
        tap(waitText(str(Res.string.settings_page_data)))
        waitText(str(Res.string.keep_data_local))
    }

    /**
     * Toggles the Material3 switch of the row labeled [label] and
     * verifies the flip. The a11y tree exposes each switch as a
     * checkable sibling node sharing its label's row band (the label
     * itself is not clickable), so the target is located by anchor
     * from a window-hierarchy dump - no hardcoded coordinates. The
     * expected end state is re-read after the click: a missed click
     * fails the test instead of silently continuing.
     */
    protected fun toggleSwitch(label: String) {
        val before = requireNotNull(switchFor(label)) {
            "no switch found for '$label' - screen had: ${visibleTexts()}"
        }
        device.click(
            (before.bounds[0] + before.bounds[2]) / 2,
            (before.bounds[1] + before.bounds[3]) / 2,
        )
        device.waitForIdle()
        // The accessibility tree can lag behind the screen: read again until it shows the flip.
        val deadline = System.currentTimeMillis() + SWITCH_FLIP_TIMEOUT_MS
        var after = switchFor(label)
        while (after?.checked != !before.checked && System.currentTimeMillis() < deadline) {
            sleep(200)
            after = switchFor(label)
        }
        if (after == null) {
            throw AssertionError("switch of '$label' vanished after the click - screen had: ${visibleTexts()}")
        }
        assertEquals(
            "switch '$label' did not flip (was ${before.checked}, wanted ${!before.checked})",
            !before.checked,
            after.checked,
        )
    }

    /** The checked state of the switch sharing [label]'s row band. */
    protected fun switchIsChecked(label: String): Boolean {
        val switch = switchFor(label)
            ?: throw AssertionError("no switch found for '$label' - screen had: ${visibleTexts()}")
        return switch.checked
    }

    /** The checkable node sharing the row band of [label], or null. */
    protected fun switchFor(label: String): SwitchInfo? {
        val xml = dumpHierarchy()
        val labelMatch = Regex(
            "<node [^>]*text=\"" + Regex.escape(label) +
                "\"[^>]*bounds=\"\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]\""
        ).find(xml) ?: return null
        val labelTop = labelMatch.groupValues[2].toInt()
        val labelBottom = labelMatch.groupValues[4].toInt()
        val switchPattern = Regex(
            "<node [^>]*checkable=\"true\" checked=\"(true|false)\"[^>]*" +
                "bounds=\"\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]\""
        )
        for (m in switchPattern.findAll(xml)) {
            val top = m.groupValues[3].toInt()
            val bottom = m.groupValues[5].toInt()
            if (top < labelBottom && bottom > labelTop) {
                return SwitchInfo(
                    IntArray(4) { m.groupValues[it + 2].toInt() },
                    m.groupValues[1] == "true",
                )
            }
        }
        return null
    }

    protected data class SwitchInfo(val bounds: IntArray, val checked: Boolean)

    /** The on-disk byte offset of [logFile] (0 when absent). */
    protected fun logOffset(logFile: File): Long = if (logFile.exists()) logFile.length() else 0L

    /** Polls [logFile] from [fromByte] until [marker] lands (429-cooldown budget). */
    protected fun waitForLogMarker(logFile: File, fromByte: Long, marker: String): List<String> {
        val deadline = System.currentTimeMillis() + 180_000
        var lines = readLogTail(logFile, fromByte)
        while (System.currentTimeMillis() < deadline && lines.none { it.contains(marker) }) {
            sleep(1_000)
            lines = readLogTail(logFile, fromByte)
        }
        return lines
    }

    protected fun dumpHierarchy(): String {
        val out = java.io.ByteArrayOutputStream()
        device.dumpWindowHierarchy(out)
        return out.toString(Charsets.UTF_8)
    }

    /** Visible texts for failure diagnostics (whole on-screen a11y tree). */
    protected fun visibleTexts(max: Int = 25): String {
        val texts = Regex("text=\"([^\"]+)\"")
            .findAll(dumpHierarchy())
            .map { it.groupValues[1] }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
        return if (texts.isEmpty()) "(none)" else texts.take(max).joinToString(" | ")
    }

    /**
     * Waits until the settings store has COMMITTED both fast-start toggles
     * (a fixed sleep can lose the write under host load; the restart
     * would then read fast start off).
     */
    protected fun awaitFastStartCommitted() {
        val deadline = System.currentTimeMillis() + DATASTORE_COMMIT_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            if (PreferenceHelper.committedBoolean(PreferenceHelper.IS_DATA_LOCAL) == true &&
                PreferenceHelper.committedBoolean(PreferenceHelper.FAST_START_ENABLED) == true
            ) {
                return
            }
            sleep(200)
        }
        throw AssertionError("the fast-start toggles were not committed within ${DATASTORE_COMMIT_TIMEOUT_MS} ms")
    }

    /** Condition-based sleep (UiAutomator 2.3.x has no raw wait). */
    protected fun sleep(millis: Long) {
        device.wait(Until.findObject(By.text("sleep_marker_unused")), millis)
    }

    protected fun tap(obj: UiObject2) {
        obj.click()
        device.waitForIdle()
    }

    protected fun waitFor(by: BySelector, message: String, timeout: Long = TIMEOUT_MS): UiObject2 {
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
    protected fun clearA11yCache() {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.clearCache()
        }
    }

    protected fun waitText(text: String, timeout: Long = TIMEOUT_MS): UiObject2 =
        waitFor(By.text(text), "expected text '$text'", timeout)

    /**
     * Waits for [by], scrolling in between polls: the overview is a
     * scrollable column whose metric cards sit under the chart panel,
     * below the fold on a short screen. Scrolls toward the end first and
     * turns around when a swipe moves nothing.
     */
    protected fun waitForScrolling(by: BySelector, message: String, timeout: Long = 60_000): UiObject2 {
        val deadline = System.currentTimeMillis() + timeout
        var towardEnd = true
        var before = visibleTexts(max = 200)
        while (System.currentTimeMillis() < deadline) {
            val obj = device.findObject(by)
            if (obj != null) return obj
            val w = device.getDisplayWidth()
            val h = device.getDisplayHeight()
            // Swipes in the card/chip area, well above the chart.
            val (fromY, toY) = if (towardEnd) 0.55 to 0.22 else 0.22 to 0.55
            device.swipe(w / 2, (h * fromY).toInt(), w / 2, (h * toY).toInt(), 12)
            sleep(400)
            val after = visibleTexts(max = 200)
            if (after == before) towardEnd = !towardEnd
            before = after
        }
        throw AssertionError("$message - screen had: ${visibleTexts()}")
    }

    /** Waits until any expected screen text is visible (splash/login in between). */
    protected fun waitAny(vararg texts: String) {
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline) {
            if (texts.any { device.findObject(By.text(it)) != null }) return
            sleep(1_000)
        }
        throw AssertionError("None of $texts became visible within 60 s")
    }

    /** Lands on the main screen from either the login screen or a warm start. */
    protected fun ensureOnOverview() {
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
    protected fun openFromMore(row: StringResource) {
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
    protected fun openHistoryDialog() {
        openFromMore(Res.string.history)
    }

    /** Lines of [logFile] from byte [fromByte] on (ASCII markers only). */
    protected fun readLogTail(logFile: File, fromByte: Long): List<String> {
        if (!logFile.exists()) return emptyList()
        val bytes = logFile.readBytes()
        if (bytes.size < fromByte) {
            // Shrunk since the offset was taken: the core's log init keeps
            // only the newest CORE_LOG_TRIM_KEEP lines of a long log, and
            // everything after those was written since. (The app log trims
            // by size at process start, before any offset is taken.)
            val lines = bytes.decodeToString().lineSequence().toList()
            val fresh = if (logFile.name == "core.log") lines.drop(CORE_LOG_TRIM_KEEP) else lines
            return fresh.filter { it.isNotBlank() }
        }
        val from = fromByte.toInt().coerceIn(0, bytes.size)
        return bytes.copyOfRange(from, bytes.size).decodeToString()
            .lineSequence()
            .filter { it.isNotBlank() }
            .toList()
    }

    companion object {
        const val TIMEOUT_MS = 10_000L

        /** The DataStore write settle before the host kills the process. */
        const val DATASTORE_COMMIT_TIMEOUT_MS = 15_000L
        /** The core's FileLog init trims a log of more than 1000 lines to its newest 500. */
        const val CORE_LOG_TRIM_KEEP = 500

        const val FIXTURE_NAME = "2026-03-05-08-00-00.csv"

        // One balance-sheet liability in the core's line form (see LiabilityLine).
        const val LIABILITY_PREFIX = "L;persist-loan;"
        const val LIABILITY_LINE = "${LIABILITY_PREFIX}Persist loan;1000;0;2026-01-01;-;-"
        const val WALLET_NAME = "Persist Wallet"

        /** The two-row deterministic BlockPit fixture (one wallet). */
        const val FIXTURE_CSV =
            "Date (UTC);Integration Name;Label;Outgoing Asset;Outgoing Amount;" +
                "Incoming Asset;Incoming Amount;Fee Asset (optional);" +
                "Fee Amount (optional);Comment (optional);Trx. ID (optional);" +
                "Source Type;Source Name\n" +
                "15.03.2026 10:00:00;$WALLET_NAME;Trade;EUR;50;;BTC;0.5;;;" +
                "persist purchase;persist-1;Manual;CITest\n" +
                "20.03.2026 11:00:00;$WALLET_NAME;Deposit;;;ETH;0.1;;;" +
                "persist deposit;persist-2;Manual;CITest\n"

        /** Fast-start marker set after a non-empty post (Kotlin app log). */
        const val SWITCH_FLIP_TIMEOUT_MS = 5_000L
        const val FAST_START_MARKER = "Fast-start state marked"
        /** C++ fast start found + loaded the persisted state blob (core log). */
        const val CORE_STATE_LOAD_MARKER = "Saved data found, loading..."
        /** The fast start found NOTHING to load (the failure shape; Kotlin app log). */
        const val CORE_STATE_MISSING_MARKER = "No saved C++ state; fast start has no values to show."
        /** The background re-parse of the last import re-posted (Kotlin app log). */
        const val CORE_REBUILD_DONE_MARKER = "Fast start (C++): background rebuild finished; re-posting from the C++ core."
    }
}
