package at.msd.friehs_bicha.cdcsvparser

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Lane sanity check: the instrumentation targets this app's package. */
@RunWith(AndroidJUnit4::class)
class AppContextCheck {

    @Test
    fun targetsAppPackage() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("at.msd.friehs_bicha.cdcsvparser", appContext.packageName)
    }
}
