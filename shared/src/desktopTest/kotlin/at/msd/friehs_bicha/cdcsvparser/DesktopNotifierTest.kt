package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.alerting.AlertMessage
import at.msd.friehs_bicha.cdcsvparser.alerting.DesktopNotifier
import at.msd.friehs_bicha.cdcsvparser.alerting.WindowsBalloon
import at.msd.friehs_bicha.cdcsvparser.logging.TerminalLog
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import at.msd.friehs_bicha.cdcsvparser.ui.platform.FileTarget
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

    /** Windows has no notify-send: its own way is asked first, and a refusal is no sent alert. */
    @Test
    fun windowsGetsItsOwnNotification() {
        val seen = mutableListOf<AlertMessage>()
        var click = {}
        val notifier = DesktopNotifier(null, balloon = { m, clicked -> seen += m; click = clicked; true }) { error("no program there") }
        var forward = 0
        notifier.onClick = { forward++ }
        assertTrue(notifier.available && notifier.post(message))
        assertEquals(listOf(message), seen)
        click()
        assertEquals(1 to RequestedScreen.NET_WORTH, forward to ScreenRequest.screen.value)
        ScreenRequest.done(RequestedScreen.NET_WORTH)
        assertFalse(DesktopNotifier(null, balloon = { _, _ -> false }) { error("no program there") }.post(message))
        assertFalse(WindowsBalloon.available("Linux") { true } || WindowsBalloon.available("Windows 11") { false } || !WindowsBalloon.available("Windows 11") { true })
        assertEquals("a".repeat(62) + "\u2026", WindowsBalloon.cut("a".repeat(64), WindowsBalloon.TITLE))
        assertEquals("a".repeat(63), WindowsBalloon.cut("a".repeat(63), WindowsBalloon.TITLE))
    }

    @Test
    fun aRefusedNotificationIsNotCountedAsSent() {
        assertFalse(DesktopNotifier(File("/bin/true")) { ProcessBuilder("false").start() }.post(message))
        // An older program: it knows neither --print-id nor --action.
        val old = DesktopNotifier(File("/bin/true")) { ProcessBuilder(if (it.any { a -> a.startsWith("--action") }) "false" else "true").start() }
        assertTrue(old.post(message))
    }

    @Test
    fun aFolderWithOtherFilesGetsOneOfTheAppsOwn() {
        val usual = File("/nowhere/CDCsvParser")
        val folder = Files.createTempDirectory("downloads").toFile()
        assertEquals(folder, DesktopApp.dataFolder(folder, usual))
        File(folder, "statement.csv").createNewFile()
        assertEquals(File(folder, "CDCsvParser"), DesktopApp.dataFolder(folder, usual))
        // The next start finds the same one.
        File(folder, "CDCsvParser").mkdirs()
        File(folder, "CDCsvParser/settings.preferences_pb").createNewFile()
        assertEquals(File(folder, "CDCsvParser"), DesktopApp.dataFolder(folder, usual))
    }

    @Test
    fun theOldFileStaysUntilTheNewOneIsWhole() {
        val folder = Files.createTempDirectory("target").toFile()
        val file = File(folder, "copy.bin").apply { writeText("last month's copy") }
        val target = FileTarget(file)
        target.write("new".toByteArray())
        assertEquals("new", file.readText())
        assertEquals(listOf("copy.bin"), folder.list()!!.toList())
        // Through a link its file is replaced.
        val link = File(folder, "link").also { Files.createSymbolicLink(it.toPath(), file.toPath()) }
        FileTarget(link).write("newer".toByteArray())
        assertTrue(Files.isSymbolicLink(link.toPath()))
        assertEquals("newer", file.readText())
        // Not replaced in place: who still reads the old file reads it whole.
        file.inputStream().use { old ->
            target.write("newest".toByteArray())
            assertEquals("newer", old.readBytes().decodeToString())
        }
    }

    @Test
    fun withoutATerminalNothingIsPrinted() {
        val before = System.out
        val printed = java.io.ByteArrayOutputStream()
        System.setOut(java.io.PrintStream(printed, true))
        try {
            TerminalLog(shown = false).println(4, "Tag", "a row text")
            assertEquals("", printed.toString())
            TerminalLog(shown = true).println(4, "Tag", "a row text")
            assertTrue("a row text" in printed.toString())
        } finally {
            System.setOut(before)
        }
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
