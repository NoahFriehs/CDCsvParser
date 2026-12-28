package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreModeMapper
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppNavHost
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The whole app on the desktop's JVM: the real core over JNI, a file imported, the Overview drawn off-screen. */
class DesktopCoreTest {

    @Test
    fun aFileIsImportedAndTheOverviewShowsIt() {
        // An umlaut and a blank: a user's folder can have both.
        val folder = File(Files.createTempDirectory("cdcsv").toFile(), "Datenträger für Müller")
        Locale.setDefault(Locale.GERMANY)
        DesktopApp.start(folder, debug = true)
        assertTrue(CoreService.isCoreInitialized, "the core library did not load")
        File("src/desktopTest/resources/cdc.csv").copyTo(File(folder, "2026-01-01-08-00-00.csv"))
        assertTrue(CoreService.importFileBlocking("2026-01-01-08-00-00.csv", CoreModeMapper.toCoreMode(AppType.CdCsvParser)!!))
        CoreService.onCoreThread { }
        val rows = Core.transactionsFeed.value.orEmpty()
        assertEquals(16, rows.size)
        // The user's language says how numbers are shown, never how the core reads and writes them.
        val balances = CoreService.query("DEPOTS").map { it.split(';')[3] }
        assertTrue(balances.any { '.' in it } && balances.none { ',' in it }, balances.toString())
        assertTrue(File(folder, "save/state").length() > 0)
        val out = File("build/desktop-overview.png")
        runBlocking(Dispatchers.Main) {
            val scene = ImageComposeScene(900, 1200, Density(1.5f)) { CdcsvTheme { AppNavHost(showLoginFirst = false) } }
            try {
                // Frames until the data of the background jobs is drawn.
                repeat(40) { frame ->
                    scene.render(frame * 50_000_000L)
                    delay(50)
                }
                out.writeBytes(scene.render(3_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            } finally {
                scene.close()
            }
        }
        assertTrue(out.length() > 10_000)
        DesktopApp.finish()
    }
}
