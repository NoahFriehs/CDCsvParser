package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import kotlin.test.Test
import kotlin.test.assertFalse

class AppStartTest {

    /** A second launch in a live process (a notification tap) must not load and parse the model again. */
    @Test
    fun theCoreStartsOncePerProcess() {
        AppStart.claim()
        assertFalse(AppStart.claim())
    }
}
