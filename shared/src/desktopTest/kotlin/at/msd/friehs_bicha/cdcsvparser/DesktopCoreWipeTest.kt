package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** What the process holds in memory follows when the model is replaced: the settings are read once, at the start. */
class DesktopCoreWipeTest {

    private fun held() = mapOf(
        "privacy mode" to Privacy.hidden, "screen protection" to SecureScreens.enabled,
        "display currency" to DisplayCurrency.state.value.code, "benchmark" to BenchmarkChoice.symbol,
        "waiting deletions" to !ImportDispatch.pendingDeletes.isEmpty,
    )

    @Test
    fun aWipeAndACopyReachWhatTheProcessHolds() = runBlocking {
        val app = RealCore()
        val name = "2026-01-01-08-00-00.csv"
        app.import(name, RealCore.blockPit("Deposit;;;EUR;1000"), RealCore.BLOCKPIT)
        fun choose(currency: String, benchmark: String) {
            UiPrefs.displayCurrency = currency
            DisplayRates.applySaved()
            BenchmarkChoice.set(benchmark)
        }
        File(app.folder, "stock_prices.json").writeText("""{"fx":{"USD":{"currentEur":0.9,"fetchedAtSec":1767225600,"daily":{"20454":0.9}}}}""")
        QuoteStores.rereadAll()
        choose("USD", "^GSPC")
        assertEquals("USD", DisplayCurrency.code)
        val copy = FullCopy.create("password", passwordCipher!!)!!

        UiPrefs.privacyMode = true
        Privacy.set(true)
        UiPrefs.secureScreens = false
        SecureScreens.set(false)
        ImportDispatch.pendingDeletes.add(name)
        assertEquals(emptySet(), CoreService.deleteAllData().failed)
        app.settle()
        val asNew = mapOf(
            "privacy mode" to false, "screen protection" to true, "display currency" to "EUR", "benchmark" to "", "waiting deletions" to false,
        )
        assertEquals(asNew, held(), "after the wipe")

        // This device's own protection stays; what the copy carries arrives.
        Privacy.set(true)
        choose("EUR", "")
        ImportDispatch.pendingDeletes.add(name)
        val header = (FullCopyFile.look(copy) as FullCopyFile.Look.Ok).header
        assertEquals(FullCopy.Opened.DONE, FullCopy.open(FullCopyFile.open(header, "password", passwordCipher!!)!!))
        app.settle()
        assertEquals(asNew + mapOf("privacy mode" to true, "display currency" to "USD", "benchmark" to "^GSPC"), held(), "after the copy")
        DesktopApp.finish()
    }
}
