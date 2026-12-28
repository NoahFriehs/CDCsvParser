package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.core.wipeHooks
import at.msd.friehs_bicha.cdcsvparser.sync.ChainSync
import at.msd.friehs_bicha.cdcsvparser.sync.SyncRunner
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.platform.connectedSourcesPage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** The connected sources on a PC: the page's button brings rows into the model, a wipe takes all of it. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopCoreSyncTest {
    private val address = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"

    private fun explorer(url: String): String = if ("/txs/chain" in url) {
        """[{"txid":"t1","status":{"confirmed":true,"block_time":1700000000},"fee":0,"vin":[{"prevout":{"scriptpubkey_address":"bc1qother","value":5000}}],""" +
            """"vout":[{"scriptpubkey_address":"$address","value":5000}]}]"""
    } else "[]"

    @Test
    fun syncNowBringsTheRowsAndAWipeTakesThem() {
        val app = RealCore()
        ChainSync.pause = {}
        ChainSync.transport = ::explorer
        val state = File(app.folder, SyncStore.STATE_FILE)
        val secret = File(app.folder, SyncStore.SECRET_FILE)

        val key = SyncStore.KrakenKey("public-part", "private-part")
        assertTrue(SyncStore.saveKrakenKey(key))
        assertEquals(key, SyncStore.krakenKey())
        assertTrue("private-part" !in secret.readText(Charsets.ISO_8859_1))

        assertTrue(SyncStore.add(SyncStore.Source("b1", SyncStore.Kind.BTC, "Cold", address)))
        pressSyncNow()
        app.settle()
        assertEquals(1, rows())
        assertEquals(1 to null, SyncStore.sources().single().let { it.lastAdded to it.error })

        // Other files take their place while a sync runs: it writes nothing more.
        val file = File(app.folder, SyncStore.sources().single().files.single())
        SyncStore.resetCursors()
        file.delete()
        ChainSync.transport = { url -> wipeHooks!!.closeSync(); explorer(url) }
        SyncRunner.syncAll()
        assertTrue(!file.exists())
        wipeHooks!!.reopenSync(startOver = true)

        assertEquals(emptySet(), runBlocking { CoreService.deleteAllData().failed })
        assertTrue(!state.exists() && !secret.exists() && SyncStore.sources().isEmpty())
        DesktopApp.finish()
    }

    private fun rows() = CoreService.onCoreThread { CoreService.codec.transactions().orEmpty().size }

    /** Presses down the left edge, where "Sync now" is the first button, until a sync has run. */
    private fun pressSyncNow() = runBlocking(Dispatchers.Main) {
        val page = assertNotNull(connectedSourcesPage, "the PC offers the page")
        val scene = ImageComposeScene(600, 900) { CdcsvTheme { Column { page() } } }
        var frame = 0L
        suspend fun settle() = repeat(6) { scene.render(frame++ * 50_000_000L); delay(15) }
        try {
            repeat(4) { settle() }
            var y = 60f
            while (y < 900f && SyncRunner.running.value.isEmpty() && SyncStore.sources().single().lastSyncMs == 0L) {
                val at = Offset(50f, y)
                scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
                scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary)
                settle()
                y += 12f
            }
            repeat(100) { if (SyncStore.sources().single().toImport.isNotEmpty() || SyncStore.sources().single().lastSyncMs == 0L) delay(50) }
            settle()
        } finally {
            scene.close()
        }
    }
}
