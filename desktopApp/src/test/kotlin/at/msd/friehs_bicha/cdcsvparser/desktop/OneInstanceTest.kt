package at.msd.friehs_bicha.cdcsvparser.desktop

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OneInstanceTest {
    // Short: a socket's path may be about 100 characters long.
    private val folder = Files.createTempDirectory("oi").toFile()

    @Test
    fun aSecondStartShowsTheFirstWindow() {
        val first = assertNotNull(OneInstance.of(folder))
        val shown = CountDownLatch(1)
        first.listen { shown.countDown() }
        assertNull(OneInstance.ofOrShown(folder))
        assertTrue(shown.await(5, TimeUnit.SECONDS))
        first.release()
    }

    /** The first one has closed its window and is still storing: the second start becomes the app once it is done. */
    @Test
    fun aStartDuringTheEndOfTheFirstWaitsForIt() {
        val first = assertNotNull(OneInstance.of(folder))
        first.listen { error("nobody sees this window any more") }
        first.stopListening()
        var pauses = 0
        val second = OneInstance.ofOrShown(folder) { if (++pauses == 3) first.release() }
        assertNotNull(second).release()
    }

    @Test
    fun oneThatNeverEndsIsGivenUp() {
        val first = assertNotNull(OneInstance.of(folder))
        assertNull(OneInstance.ofOrShown(folder, limitMs = 1_000) { })
        first.release()
    }
}
