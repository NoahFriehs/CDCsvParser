package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.util.SecretCipher
import at.msd.friehs_bicha.cdcsvparser.util.UnreadableSecretException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Whole Kraken passes against an account that counts its calls. */
class KrakenPassTest {

    @get:Rule
    val dir = TemporaryFolder()

    private val transport = KrakenSync.transport
    private val pause = KrakenSync.pause
    private val key = SyncStore.KrakenKey("k", "c2VjcmV0")

    /** Trade times, one a minute. */
    private val trades = (0 until 3000).map { 1_700_000_000L + it * 60 }

    @Before
    fun setUp() {
        AppDirs.init(Path(dir.root.path))
        KrakenSync.pause = {}
        SyncStore.add(SyncStore.Source("kraken-1", SyncStore.Kind.KRAKEN, "Kraken"))
    }

    @After
    fun tearDown() {
        KrakenSync.transport = transport
        KrakenSync.pause = pause
    }

    private fun arg(body: String, name: String) = body.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.toLong()

    private fun answer(path: String, body: String): String {
        val list = if (path == KrakenApi.TRADES_PATH) "trades" else "ledger"
        val times = if (list == "trades") trades else listOf(1_700_000_000L)
        val hits = times.filter { it > (arg(body, "start") ?: 0) && it <= (arg(body, "end") ?: Long.MAX_VALUE) }.sortedDescending()
        val page = hits.drop(arg(body, "ofs")!!.toInt()).take(50)
        return page.joinToString(",", """{"error":[],"result":{"$list":{""", """},"count":${hits.size}}}""") { """"T$it":{"time":$it.5}""" }
    }

    private val limit = """{"error":["EAPI:Rate limit exceeded"]}"""

    private fun source() = SyncStore.sources().single()
    private fun stored(i: Int) = File(dir.root, source().files[i]).takeIf { it.exists() }?.readLines()?.drop(1).orEmpty()

    /** Kraken allows [calls] calls per sync, then only refuses. */
    private fun syncWith(calls: Int): KrakenSync.Result {
        var left = calls
        KrakenSync.transport = { path, body, _ -> if (left-- > 0) answer(path, body) else limit }
        return KrakenSync.sync(source(), key)
    }

    @Test
    fun aLongHistoryArrivesOverSeveralLimitedSyncs() {
        repeat(5) { syncWith(calls = 25) }
        assertEquals(3000, stored(0).size)
        assertEquals("the ledger follows the trades", 1, stored(1).size)
        assertEquals(trades.last(), source().cursor)
        assertEquals(null, source().backfill)
    }

    @Test
    fun aSingleRefusedCallNowAndThenDoesNotStopThePass() {
        var calls = 0
        KrakenSync.transport = { path, body, _ -> if (++calls % 20 == 0) limit else answer(path, body) }
        assertEquals(null, KrakenSync.sync(source(), key).error)
        assertEquals(3000, stored(0).size)
    }

    /** The process dies in the ledger fetch: what is stored is still to be imported. */
    @Test
    fun rowsStoredBeforeAKillAreStillImportedByTheNextSync() {
        KrakenSync.transport = { path, body, _ ->
            if (path == KrakenApi.LEDGERS_PATH) throw IllegalStateException("killed") else answer(path, body)
        }
        runCatching { KrakenSync.sync(source(), key) }
        assertTrue(stored(0).isNotEmpty())
        KrakenSync.transport = { path, body, _ -> answer(path, body) }
        KrakenSync.sync(source(), key)
        assertTrue("${source().toImport}", source().files[0] in source().toImport)
    }

    /** Removed and connected again while a pass still runs: the old pass must not move the new source's cursor. */
    @Test
    fun aPassOfARemovedSourceWritesNothing() {
        val old = source()
        KrakenSync.transport = { path, body, _ ->
            if (path == KrakenApi.LEDGERS_PATH && SyncStore.sources().any { it.id == old.id }) {
                SyncStore.remove(old.id)
                SyncStore.add(SyncStore.Source("kraken-2", SyncStore.Kind.KRAKEN, "Kraken"))
            }
            answer(path, body)
        }
        KrakenSync.sync(old, key)
        assertEquals(0L, source().cursor)
        assertTrue(stored(0).isEmpty() && stored(1).isEmpty())
    }

    /** The same for a copy opened in the middle of a pass: its files hold fewer rows than the pass believes. */
    @Test
    fun aPassUnderAnOpenedCopyDoesNotSkipRows() {
        for (list in listOf(KrakenApi.TRADES_PATH, KrakenApi.LEDGERS_PATH)) {
            var opened = false
            KrakenSync.transport = { path, body, _ ->
                if (path == list && !opened) {
                    opened = true
                    source().files.forEach { File(dir.root, it).writeText("header\n") }
                    SyncStore.forgetProgress()
                }
                answer(path, body)
            }
            runCatching { KrakenSync.sync(source(), key) }
            assertEquals(list, 0L to 0L, source().cursor to source().cursor2)
            KrakenSync.sync(source(), key)
            assertEquals(list, 3000 to 1, stored(0).size to stored(1).size)
        }
    }

    @Test
    fun aKeystoreThatDoesNotAnswerIsNoLostKey() {
        val stored = SyncStore.cipherProvider
        val good = TestCipher(3)
        try {
            SyncStore.cipherProvider = { good }
            assertTrue(SyncStore.saveKrakenKey(key))
            assertEquals(key, SyncStore.krakenKey())
            SyncStore.cipherProvider = { throw java.security.ProviderException("busy") }
            assertEquals("key busy", KrakenSync.sync(SyncStore.sources().first()).error)
            assertTrue(!SyncStore.saveKrakenKey(key))
            // Another key: this one cannot be read any more.
            SyncStore.cipherProvider = { TestCipher(4) }
            assertEquals("no key", KrakenSync.sync(SyncStore.sources().first()).error)
        } finally {
            SyncStore.cipherProvider = stored
        }
    }
}

/** AES-GCM under a key of [fill] bytes, as the platforms' ciphers do it. */
private class TestCipher(fill: Byte) : SecretCipher {
    private val key = SecretKeySpec(ByteArray(32) { fill }, "AES")

    override fun seal(plain: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").let { it.init(Cipher.ENCRYPT_MODE, key); it.iv + it.doFinal(plain) }

    override fun open(sealed: ByteArray): ByteArray = try {
        Cipher.getInstance("AES/GCM/NoPadding").let { it.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 0, 12)); it.doFinal(sealed, 12, sealed.size - 12) }
    } catch (e: AEADBadTagException) {
        throw UnreadableSecretException("another key", e)
    }
}
