package at.msd.friehs_bicha.cdcsvparser.sync

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.sync.ChainKeys.Script
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlinx.io.files.Path
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The address sync against explorers that answer from a map. */
class ChainSyncTest {

    @get:Rule
    val dir = TemporaryFolder()

    private val transport = ChainSync.transport
    private val pause = ChainSync.pause

    private val xpub =
        "xpub6D4BDPcP2GT577Vvch3R8wDkScZWzQzMMUm3PWbmWvVJrZwQY4VUNgqFJPMM3No2dFDFGTsxxpG5uJh7n7epu4trkrX7x7DogT5Uv6fcLW5"
    private val key = ChainKeys.parseExtended(xpub)
    private val ethAddress = "0x00000000000000000000000000000000000000aa"

    @Before
    fun setUp() {
        AppDirs.init(Path(dir.root.path))
        ChainSync.pause = {}
    }

    @After
    fun tearDown() {
        ChainSync.transport = transport
        ChainSync.pause = pause
    }

    private fun connect(kind: SyncStore.Kind, address: String, label: String = "Ledger", id: String = "s1"): SyncStore.Source {
        SyncStore.add(SyncStore.Source(id, kind, label, address))
        return SyncStore.sources().single { it.id == id }
    }

    private fun rows(source: SyncStore.Source): List<String> =
        File(dir.root, source.files.first()).takeIf { it.exists() }?.readLines()?.drop(1).orEmpty()

    private fun counts(n: Int) = """{"chain_stats":{"tx_count":$n},"mempool_stats":{"tx_count":0}}"""

    private fun mempoolTx(id: String, time: Long, from: String, to: String, sats: Long) =
        """{"txid":"$id","status":{"confirmed":true,"block_time":$time},
           "vin":[{"prevout":{"scriptpubkey_address":"$from","value":$sats}}],
           "vout":[{"scriptpubkey_address":"$to","value":$sats}]}"""

    @Test
    fun aKeyWithManyReceiveAddressesStillReadsItsChange() {
        val change = ChainKeys.address(key, 1, 0)
        var batches = 0
        val scan = ChainSync.scan(key) { batch -> if (++batches <= 20) batch.toSet() else emptySet() }
        assertTrue("change address scanned", change in scan.all)
        assertFalse(scan.capped)
    }

    @Test
    fun anAccountOfSegwitAddressesExportedAsXpubIsFound() {
        val segwit = ChainKeys.address(key.copy(script = Script.P2WPKH), 0, 0)
        ChainSync.transport = { url ->
            when {
                "/txs/chain" in url -> "[" + mempoolTx("t1", 1_700_000_000, "bc1qother", segwit, 5000) + "]"
                url.endsWith(segwit) -> counts(1)
                else -> counts(0)
            }
        }
        val source = connect(SyncStore.Kind.BTC, xpub)
        assertNull(ChainSync.sync(source).error)
        assertEquals(1, rows(source).size)
    }

    @Test
    fun anUnreadableCountFailsTheSyncInsteadOfEndingTheScan() {
        ChainSync.transport = { "<html>maintenance</html>" }
        assertNotNull(ChainSync.sync(connect(SyncStore.Kind.BTC, xpub)).error)
    }

    @Test
    fun aDeletedHistoryFileIsReadFromTheStartAgain() {
        val asked = ArrayList<String>()
        ChainSync.transport = { url ->
            asked += url
            if ("action=txlist&" in url) {
                """{"message":"OK","result":[{"hash":"h1","from":"0xbb","to":"$ethAddress","timeStamp":"1700000000","value":"5","blockNumber":"900"}]}"""
            } else {
                """{"message":"No transactions found","result":[]}"""
            }
        }
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        ChainSync.sync(source)
        assertEquals(1, rows(source).size)
        assertTrue(SyncStore.sources().single().cursor == 900L)
        File(dir.root, source.files.first()).delete()
        asked.clear()
        ChainSync.sync(SyncStore.sources().single())
        assertTrue(asked.first(), "startblock=0&" in asked.first())
        assertEquals(1, rows(source).size)
    }

    private fun ethExplorer(vararg blocks: Int, onList: () -> Unit = {}): (String) -> String = { url ->
        if ("action=txlist&" in url) {
            onList()
            val start = url.substringAfter("startblock=").substringBefore('&').toInt()
            blocks.filter { it >= start }.joinToString(",", """{"message":"OK","result":[""", "]}") {
                """{"hash":"h$it","from":"0xbb","to":"$ethAddress","timeStamp":"${1_700_000_000 + it}","value":"5","blockNumber":"$it"}"""
            }
        } else {
            """{"message":"No transactions found","result":[]}"""
        }
    }

    /** A copy with older rows is opened while a sync runs: what lies between the two must be fetched again. */
    @Test
    fun aSyncUnderAnOpenedCopyDoesNotSkipRows() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        val file = File(dir.root, source.files.first())
        ChainSync.transport = ethExplorer(10)
        ChainSync.sync(source)
        val older = file.readText()
        ChainSync.transport = ethExplorer(10, 15, 20)
        ChainSync.sync(SyncStore.sources().single())
        var opened = false
        ChainSync.transport = ethExplorer(10, 15, 20, 30) {
            if (!opened) {
                opened = true
                file.writeText(older)
                SyncStore.forgetProgress()
            }
        }
        runCatching { ChainSync.sync(SyncStore.sources().single()) }
        assertEquals("the older sync writes nothing", older, file.readText())
        ChainSync.sync(SyncStore.sources().single())
        assertEquals(4, rows(source).size)
    }

    /** Between the two sets of files a sync reads and writes nothing, and one that began before the exchange stays ended after it. */
    @Test
    fun aSyncEndsWhileTheFilesAreExchanged() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        ChainSync.transport = ethExplorer(10) { SyncStore.close() }
        assertThrows(SyncStore.ReplacedException::class.java) { ChainSync.sync(source) }
        assertThrows(SyncStore.ReplacedException::class.java) { ChainSync.sync(SyncStore.sources().single()) }
        val during = SyncStore.sources().single()
        SyncStore.reopen(startOver = false)
        assertThrows(SyncStore.ReplacedException::class.java) { SyncStore.update(during) { it.copy(cursor = 99) } }
        assertTrue(rows(source).isEmpty())
        // Nothing was replaced in the end: the next one goes on as usual.
        ChainSync.transport = ethExplorer(10)
        ChainSync.sync(SyncStore.sources().single())
        assertEquals(1, rows(source).size)
    }

    /** "Delete all data", then a full copy that holds a file of the same name, all while a sync still waits for the network. */
    @Test
    fun aSyncFromBeforeAWipeLeavesTheCopysFileAlone() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        val file = File(dir.root, source.files.first())
        ChainSync.transport = ethExplorer(10) {
            WipeEpoch.bumpData()
            File(dir.root, SyncStore.STATE_FILE).delete()
            SyncStore.close()
            file.writeText("the copy's rows")
            SyncStore.reopen(startOver = true)
        }
        SyncRunner.syncAll()
        assertEquals("the copy's rows", file.readText())
    }

    @Test
    fun aResetOfTheCursorsForgetsNoFileThatWaitsForItsImport() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        ChainSync.transport = ethExplorer(10)
        ChainSync.sync(source)
        assertEquals(10L, SyncStore.sources().single().cursor)
        SyncStore.resetCursors()
        val after = SyncStore.sources().single()
        assertEquals(0L, after.cursor)
        assertEquals(source.files, after.toImport)
    }

    private fun keepData(keep: Boolean) {
        StartupPrefs.keepNothing = !keep
        LocalData.load()
    }

    @Test
    fun aSyncWritesNothingOnceNoDataIsKept() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        ChainSync.transport = ethExplorer(10) { keepData(false) }
        try {
            runCatching { ChainSync.sync(source) }
            assertFalse(LocalData.keeps)
            assertFalse(File(dir.root, source.files.first()).exists())
        } finally {
            keepData(true)
        }
    }

    @Test
    fun theSameAddressIsNotConnectedTwice() {
        connect(SyncStore.Kind.ETH, ethAddress, "Ledger", "s1")
        SyncStore.add(SyncStore.Source("s2", SyncStore.Kind.ETH, "Cold wallet", ethAddress.uppercase().replace("0X", "0x")))
        assertEquals(listOf("s1"), SyncStore.sources().map { it.id })
    }

    /** A restored phone has the rows, not the source: adding the address again must find its file. */
    @Test
    fun anAddressAddedAgainContinuesItsOldFile() {
        val before = connect(SyncStore.Kind.ETH, ethAddress, "Ledger", "s1").files
        File(dir.root, SyncStore.STATE_FILE).delete()
        assertEquals(before, connect(SyncStore.Kind.ETH, ethAddress, "Cold wallet", "s2").files)
    }

    @Test
    fun aTornLastLineIsNotGluedToTheNextRow() {
        val file = File(dir.root, "sync-x.csv").apply { writeText("h\n1,a\n2,b") }
        SyncStore.appendRows("sync-x.csv", "h", listOf("3,c"))
        assertEquals("3,c", file.readLines().last())
    }

    private fun ethRows(rows: List<String>) =
        if (rows.isEmpty()) """{"message":"No transactions found","result":[]}""" else """{"message":"OK","result":[${rows.joinToString(",")}]}"""

    private fun native(block: Int) =
        """{"hash":"h$block","from":"0xbb","to":"$ethAddress","timeStamp":"${1_700_000_000 + block}","value":"5","blockNumber":"$block"}"""

    private fun token(block: Int) =
        """{"hash":"t$block","from":"0xbb","to":"$ethAddress","timeStamp":"${1_700_000_000 + block}","value":"5","blockNumber":"$block",
           "tokenSymbol":"DAI","tokenDecimal":"2","contractAddress":"0x6b175474e89094c44da98b954eedeac495271d0f","logIndex":"1"}"""

    private fun hashes(source: SyncStore.Source) = rows(source).map { ChainApi.idOf(it).substringBefore(':') }.sorted()

    /** Two transactions arrive while the lists are read one after the other. */
    @Test
    fun aPaymentMinedBetweenTheListsIsNotSkipped() {
        var natives = listOf(10)
        var tokens = emptyList<Int>()
        ChainSync.transport = { url ->
            val start = url.substringAfter("startblock=").substringBefore('&').toInt()
            when {
                "action=txlist&" in url -> ethRows(natives.filter { it >= start }.map(::native)).also {
                    natives = listOf(10, 11)
                    tokens = listOf(12)
                }
                "action=tokentx&" in url -> ethRows(tokens.filter { it >= start }.map(::token))
                else -> ethRows(emptyList())
            }
        }
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        repeat(2) { ChainSync.sync(SyncStore.sources().single()) }
        assertEquals(listOf("h10", "h11", "t12"), hashes(source))
    }

    @Test
    fun anEthereumListThatFailsKeepsTheOthersRows() {
        for (broken in listOf("txlist&", "tokentx&", "txlistinternal&")) {
            SyncStore.sources().forEach { SyncStore.remove(it.id) }
            val source = connect(SyncStore.Kind.ETH, ethAddress)
            fun explorer(failing: Boolean): (String) -> String = { url ->
                when {
                    failing && "action=$broken" in url -> "<html>maintenance</html>"
                    "action=txlist&" in url -> ethRows(listOf(native(10)))
                    "action=tokentx&" in url -> ethRows(listOf(token(12)))
                    else -> ethRows(emptyList())
                }
            }
            ChainSync.transport = explorer(failing = true)
            assertEquals(broken, "reply", ChainSync.sync(source).error)
            assertEquals(broken, listOf("h10", "t12").filterNot { (it == "h10" && broken == "txlist&") || (it == "t12" && broken == "tokentx&") }, hashes(source))
            ChainSync.transport = explorer(failing = false)
            assertNull(ChainSync.sync(SyncStore.sources().single()).error)
            assertEquals(broken, listOf("h10", "t12"), hashes(source))
        }
    }

    /** A source synced before the token transfers had a cursor of their own goes on where both stood. */
    @Test
    fun anOlderEthereumSourceContinuesBothLists() {
        val source = connect(SyncStore.Kind.ETH, ethAddress)
        SyncStore.update(source.id) { it.copy(cursor = 900) }
        val asked = ArrayList<String>()
        ChainSync.transport = { url -> asked += url; if ("action=txlist&" in url) ethRows(listOf(native(950))) else "<html>" }
        SyncStore.appendRows(source.files.first(), ChainApi.HEADER, listOf("2023-11-14 22:13:20,in,ETH,1,old,ethereum"))
        ChainSync.sync(SyncStore.sources().single())
        assertTrue("startblock=900&" in asked.first { "tokentx" in it })
        asked.clear()
        ChainSync.sync(SyncStore.sources().single())
        assertTrue("startblock=950&" in asked.first { "action=txlist&" in it })
        assertTrue("startblock=900&" in asked.first { "tokentx" in it })
    }

    @Test
    fun bitcoinCashKeepsWhatItReadBeforeAFailure() {
        val own = "qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a"
        val hashes = (1..15).map { "h$it" }
        var details = 0
        ChainSync.transport = { url ->
            when {
                "/dashboards/address/" in url ->
                    """{"data":{"$own":{"address":{"transaction_count":15},"transactions":[${hashes.joinToString(",") { "\"$it\"" }}]}}}"""
                details++ == 0 -> url.substringAfterLast('/').split(',').joinToString(",", """{"data":{""", "}}") {
                    """"$it":{"transaction":{"hash":"$it","time":"2026-11-20 22:50:46","block_id":9},"inputs":[],"outputs":[{"recipient":"$own","value":10}]}"""
                }
                else -> throw ChainSync.ExplorerException("network")
            }
        }
        val source = connect(SyncStore.Kind.BCH, "BITCOINCASH:" + own.uppercase())
        assertEquals("network", ChainSync.sync(source).error)
        assertEquals(10, rows(source).size)
    }

    @Test
    fun aQuoteInTheLabelStaysOutOfTheFile() {
        val tx = ChainApi.UtxoTx("t1", 1_700_000_000, emptyList(), listOf("a" to 5L))
        assertFalse('"' in ChainApi.renderUtxo(listOf(tx), setOf("a"), "BTC", "\"Cold").single())
    }
}
