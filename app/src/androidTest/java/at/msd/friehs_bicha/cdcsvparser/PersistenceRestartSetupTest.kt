package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.sheetLines
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SETUP legs of the persistence-across-restart sequence. Each test
 * builds the pre-restart state that the matching assertion leg in
 * [PersistenceRestartAssertTest] verifies AFTER the host has killed the
 * process (a host-side `am force-stop`, root context - the only restart
 * the same-process same-uid connected layout permits).
 *
 * Every leg wipes the persisted state first, so each starts at the
 * pristine first-install point: the very first boot of this install
 * shows the sign-in screen (the first-start flag is part of the wiped
 * settings store) - [PersistenceRestartSupport.ensureOnMain] skips it,
 * which also clears the flag: every later cold start (the restarts
 * under test) goes straight to the main screen.
 *
 * Run through the lane, ONE leg per `am instrument` invocation - never
 * as part of the plain suite (the lane orchestrates the kill between a
 * leg and its assertion).
 */
internal class PersistenceRestartSetupTest : PersistenceRestartSupport(wipesAtStart = true) {

    override fun beforeLaunch() {
        // The fixture is written BEFORE the launch: the main screen
        // snapshots the files dir at composition time, a file created
        // later would not make the history button appear.
        File(target.filesDir, FIXTURE_NAME).writeText(FIXTURE_CSV)
    }

    /**
     * Leg 1 setup: an imported fixture (the C++ state save and the
     * fast-start marker both happen during the parse) and the two fast-start
     * toggles flipped through the settings screen, so the settings
     * store is written by the app process itself - the only writer the
     * restarted process will read.
     */
    @Test
    fun importFixtureAndArmFastStart() {
        ensureOnOverview()
        importFixture()

        // The marker is set right after the first posted overview:
        // wait on its own log line instead of assuming it happened.
        val saveLines = waitForLogMarker(appLog, appLogAtLaunch, FAST_START_MARKER)
        assertTrue(
            "fast-start marker never logged; app log tail: ${saveLines.takeLast(15)}",
            saveLines.any { it.contains(FAST_START_MARKER) },
        )

        openSettings()
        toggleSwitch(str(Res.string.keep_data_local))
        // The host kills the process right after this leg: an uncommitted
        // toggle would make the restart land on the main screen and the
        // assertion fail for the wrong reason.
        awaitFastStartCommitted()
    }

    /**
     * Leg 2 setup: the fast-start switch flipped through the
     * settings screen on an otherwise pristine install (no import) -
     * the plain settings-store-across-restart case.
     */
    @Test
    fun flipFastStartToggles() {
        ensureOnOverview()
        openSettings()
        toggleSwitch(str(Res.string.keep_data_local))
        awaitFastStartCommitted()
    }

    /**
     * Leg 3 setup: an import, then one liability on the balance sheet
     * (the core auto-saves it into the store). Fast start stays OFF (the
     * seeded baseline), so the restarted process does not load the store
     * on launch - the import there must keep the sheet on its own.
     */
    @Test
    fun importFixtureAndAddLiability() {
        ensureOnOverview()
        importFixture()
        assertTrue(
            "the core rejected the liability line",
            CoreService.sheetUpsert(LIABILITY_LINE),
        )
        assertTrue(
            "liability missing right after the upsert",
            CoreService.sheetLines("L").any { it.startsWith(LIABILITY_PREFIX) },
        )
    }
}
