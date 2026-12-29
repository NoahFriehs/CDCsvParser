package at.msd.friehs_bicha.cdcsvparser

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_import_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_add_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_activity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tab_holdings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The data pages before the first import. Its own lane leg: a model posted
 * by any other test stays for the whole process, and with it these pages.
 */
internal class EmptyModelUiTest : PersistenceRestartSupport(wipesAtStart = true) {

    @Test
    fun everyDataPageOffersTheImportAndActivityAnEntryByHand() {
        ensureOnOverview()
        InstrumentationRegistry.getArguments().getString("lang")?.let { assertEquals("app language", it, Locale.getDefault().language) }

        tap(waitText(str(Res.string.tab_holdings)))
        tap(waitText(str(Res.string.upload_file)))
        // The system's file picker is another app's window.
        assertTrue("the import opened no picker", device.wait(Until.gone(By.pkg(target.packageName).depth(0)), TIMEOUT_MS))
        device.pressBack()
        waitText(str(Res.string.upload_file))

        tap(waitText(str(Res.string.tab_activity)))
        waitText(str(Res.string.upload_file))
        tap(waitText(str(Res.string.manual_add_link)))
        waitText(str(Res.string.manual_dialog_title))
        device.pressBack()
        assertTrue("the dialog stayed", device.wait(Until.gone(By.text(str(Res.string.manual_dialog_title))), TIMEOUT_MS))

        openFromMore(Res.string.tax_title)
        waitText(str(Res.string.upload_file))
        device.pressBack()
        openFromMore(Res.string.flows_title)
        waitText(str(Res.string.flows_import_bank))
    }
}
