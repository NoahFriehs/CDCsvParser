package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.alerting.AlertMessage
import at.msd.friehs_bicha.cdcsvparser.alerting.DesktopNotifier
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopNotifierTest {
    private val message = AlertMessage("G", "g1", "-10 % & more", "House <b>: 5 > 4", RequestedScreen.NET_WORTH)

    @Test
    fun namesAreTextNeitherOptionsNorMarkup() {
        val command = DesktopNotifier.commandFor(message, "notify-send", replaces = "7")
        assertTrue("--replace-id=7" in command)
        assertEquals(listOf("--", "-10 % & more", "House &lt;b&gt;: 5 &gt; 4"), command.takeLast(3))
    }

    @Test
    fun aClickOpensTheScreenAndTheNextOneReplacesIt() {
        val commands = mutableListOf<List<String>>()
        val clicked = CountDownLatch(1)
        // Stands in for the program: the id, then the click.
        val notifier = DesktopNotifier(File("/bin/true")) { command ->
            commands += command
            ProcessBuilder("printf", "42\\ndefault\\n").start()
        }
        notifier.onClick = { clicked.countDown() }
        assertTrue(notifier.post(message))
        assertTrue(clicked.await(5, TimeUnit.SECONDS))
        assertEquals(RequestedScreen.NET_WORTH, ScreenRequest.screen.value)
        ScreenRequest.done(RequestedScreen.NET_WORTH)
        notifier.post(message)
        assertFalse(commands[0].any { it.startsWith("--replace-id") })
        assertTrue("--replace-id=42" in commands[1])
    }

    @Test
    fun aSystemWithoutTheProgramSendsNothing() {
        assertNull(DesktopNotifier.find(Files.createTempDirectory("empty").toString()))
        val none = DesktopNotifier(null) { error("nothing to start") }
        assertFalse(none.available || none.post(message))
    }

    @Test
    fun onlyTheAppsOwnFolderIsClosedToOthers() {
        val usual = File("/nowhere/CDCsvParser")
        val folder = Files.createTempDirectory("named").toFile()
        assertTrue(DesktopApp.isOurs(folder, usual) && DesktopApp.isOurs(usual, usual))
        File(folder, "instance.lock").createNewFile()
        assertTrue(DesktopApp.isOurs(folder, usual))
        File(folder, "holiday.jpg").createNewFile()
        assertFalse(DesktopApp.isOurs(folder, usual))
        File(folder, "settings.preferences_pb").createNewFile()
        assertTrue(DesktopApp.isOurs(folder, usual))
    }
}
