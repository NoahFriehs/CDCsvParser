package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.io.files.Path
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.setLastModified
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

class HistoryFileUtilTest {

    @Rule
    @JvmField
    val tmp = TemporaryFolder()  // @JvmField: JUnit reads the rule as a FIELD

    private val now = 1_730_000_000_000L  // arbitrary, far from the 30-d math

    private fun mk(name: String, content: String, mtime: Long): Path {
        val f = tmp.newFile(name).toKotlinxPath()
        f.writeText(content)
        assertTrue("test precondition: mtime must stick", f.setLastModified(mtime))
        return f
    }

    // ---------- sha256 ----------

    @Test
    fun sha256MatchesTheJdkDigestAcrossBlockBoundaries() {
        val random = java.util.Random(7)
        for (size in listOf(0, 1, 55, 56, 63, 64, 65, 119, 120, 1000, 1 shl 20)) {
            val bytes = ByteArray(size).also(random::nextBytes)
            val jdk = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
            assertEquals("size $size", jdk, HistoryFileUtil.sha256(bytes))
        }
    }

    @Test
    fun sha256MatchesKnownVectorAndIsStable() {
        // NIST known answer: SHA-256("abc").
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a3" +
                "96177a9cb410ff61f20015ad",
            HistoryFileUtil.sha256("abc".toByteArray())
        )
        assertEquals(HistoryFileUtil.sha256("abc".toByteArray()), HistoryFileUtil.sha256("abc".toByteArray()))
    }

    @Test
    fun sha256DiffersForDifferentContent() {
        assertTrue(HistoryFileUtil.sha256("abc".toByteArray()) != HistoryFileUtil.sha256("abd".toByteArray()))
    }

    // ---------- findIdentical (dedup) ----------

    @Test
    fun findIdenticalMatchesSameContentUnderDifferentFilenames() {
        val a = mk("2026-01-01-00-00-00.csv", "1,2,3\n", now - 1000)
        val c = mk("2026-01-02-00-00-00.csv", "0,0,0\n", now - 500)
        val b = mk("2026-01-03-00-00-00.csv", "1,2,3\n", now - 100)
        // The incoming upload is the same content again (a re-upload).
        val hit = HistoryFileUtil.findIdentical(listOf(c, a, b), "1,2,3\n".toByteArray())
        assertEquals(a.name, hit?.name)  // first content-identical file wins
    }

    @Test
    fun findIdenticalRejectsOneByteDifference() {
        val a = mk("a.csv", "1,2,3\n", now)
        val b = mk("b.csv", "1,2,4\n", now)
        assertEquals(null, HistoryFileUtil.findIdentical(listOf(a, b), "9,9,9\n".toByteArray()))
    }

    @Test
    fun findIdenticalRejectsSameSizeDifferentContentAndDifferentSize() {
        val sameSizeDiff = mk("s.csv", "abcde", now)
        val otherSize = mk("o.csv", "abcdeFG", now)
        assertEquals(null, HistoryFileUtil.findIdentical(listOf(sameSizeDiff), "abxde".toByteArray()))
        assertEquals(null, HistoryFileUtil.findIdentical(listOf(otherSize), "abc".toByteArray()))
    }

    @Test
    fun findIdenticalOnEmptyListIsNull() {
        assertEquals(null, HistoryFileUtil.findIdentical(emptyList(), "x".toByteArray()))
    }

    // ---------- purgeCandidates ----------

    @Test
    fun purgeIsStrictlyOlderThanTheCutoff() {
        val boundary = now - HistoryFileUtil.PURGE_MAX_AGE_MS
        val exactly30dOld = mk("exact.csv", "x", boundary)
        val oneMsOlder = mk("older.csv", "x", boundary - 1)
        val fresh = mk("fresh.csv", "x", now - 1)
        val out = HistoryFileUtil.purgeCandidates(listOf(exactly30dOld, oneMsOlder, fresh), now)
        assertEquals(listOf<Path>(oneMsOlder), out)
    }

    @Test
    fun purgeEmptyListIsEmpty() {
        assertTrue(HistoryFileUtil.purgeCandidates(emptyList(), now).isEmpty())
    }

    @Test
    fun purgeAllOldReturnsAllSortedNewestFirstAndAllNewIsNone() {
        val old3 = mk("old3.csv", "x", now - 31 * 24 * 60 * 60 * 1000L)
        val old1 = mk("old1.csv", "x", now - 31 * 24 * 60 * 60 * 1000L - 500)
        val old2 = mk("old2.csv", "x", now - 31 * 24 * 60 * 60 * 1000L - 250)
        val new1 = mk("new1.csv", "x", now - 1000)
        val allOld = HistoryFileUtil.purgeCandidates(listOf(old1, old2, old3), now)
        assertEquals(listOf<Path>(old3, old2, old1), allOld)
        assertTrue(HistoryFileUtil.purgeCandidates(listOf(new1), now).isEmpty())
    }

    @Test
    fun purgeRespectsCustomMaxAge() {
        val justInside = mk("in.csv", "x", now - 5_000)
        val justOutside = mk("out.csv", "x", now - 5_001)
        val out = HistoryFileUtil.purgeCandidates(listOf(justInside, justOutside), now, maxAgeMs = 5_000)
        assertEquals(listOf<Path>(justOutside), out)
    }

    /** A connected source owns its file: it goes with the source, not by age. */
    @Test
    fun purgeLeavesTheFilesOfConnectedSources() {
        val synced = mk("sync-eth-1.csv", "x", now - 60 * 24 * 60 * 60 * 1000L)
        assertTrue(HistoryFileUtil.purgeCandidates(listOf(synced), now).isEmpty())
    }

    // ---------- normalizeCombinedSelection ----------

    @Test
    fun normalizeCombinedSelectionDropsBlanksAndTrims() {
        assertEquals(
            listOf("a.csv", "b.csv"),
            HistoryFileUtil.normalizeCombinedSelection(listOf(" a.csv ", "", "  ", "b.csv"))
        )
    }

    @Test
    fun normalizeCombinedSelectionKeepsFirstOccurrenceOrder() {
        // Case-sensitive: "B.csv" is a different name (file names carry the
        // timestamp, never a case variant).
        assertEquals(
            listOf("b.csv", "a.csv", "B.csv"),
            HistoryFileUtil.normalizeCombinedSelection(listOf("b.csv", "a.csv", "b.csv", "B.csv"))
        )
    }

    @Test
    fun normalizeCombinedSelectionEmptyStaysEmpty() {
        assertTrue(HistoryFileUtil.normalizeCombinedSelection(emptyList()).isEmpty())
        assertTrue(HistoryFileUtil.normalizeCombinedSelection(listOf("", "  ")).isEmpty())
    }

    @Test
    fun normalizeCombinedSelectionIsIdempotent() {
        val once = HistoryFileUtil.normalizeCombinedSelection(listOf("a.csv", " b.csv ", "a.csv"))
        assertEquals(once, HistoryFileUtil.normalizeCombinedSelection(once))
    }

    // ---------- dedup refresh ordering ----------

    @Test
    fun dedupRefreshMakesTheFileSortNewestAgain() {
        val refreshed = mk("dup.csv", "s", now - 50_000)
        val other = mk("other.csv", "s", now - 10_000)
        // What the dedup path does: touch the existing entry.
        assertTrue(refreshed.setLastModified(now))
        val sorted = listOf(other, refreshed).sortedByDescending { it.lastModified() }
        assertEquals(refreshed.name, sorted.first().name)
    }

    @Test
    fun dateRangeStartsBelowTheAccountLinesOfABitpandaExport() {
        val lines = sequenceOf(
            "\"Disclaimer: no guarantee\"",
            "\"Test Person, 1990-01-01\"",
            "\"Account opened at: 2021-01-01T00:00:00+01:00\"",
            "\"Transaction ID\",Timestamp,\"Transaction Type\",In/Out",
            "T1,2022-01-03T10:00:00+01:00,buy,outgoing",
            "T2,2022-08-07T10:00:00+02:00,sell,incoming",
        )
        assertEquals(LocalDate(2022, 1, 3) to LocalDate(2022, 8, 7), HistoryFileUtil.dateRange(lines))
    }

    @Test
    fun dateRangeSpansTheFirstDayOfEachDataLine() {
        val blockPit = sequenceOf(
            "Date (UTC);Integration Name;Label",
            "15.03.2026 10:00:00;Persist Wallet;Trade;EUR;50",
            "20.03.2026 11:00:00;Persist Wallet;Deposit;;;ETH;0.1",
        )
        assertEquals(
            LocalDate(2026, 3, 15) to LocalDate(2026, 3, 20),
            HistoryFileUtil.dateRange(blockPit),
        )
        // ISO rows, any order; the header's own date does not count.
        val cdc = sequenceOf("Timestamp (UTC) 2020-01-01", "2024-02-08 18:19:24,Buy,BTC", "2023-12-31 09:00:00,Sell,ETH")
        assertEquals(
            LocalDate(2023, 12, 31) to LocalDate(2024, 2, 8),
            HistoryFileUtil.dateRange(cdc),
        )
        // Only US-style or no dates: no range rather than a guessed one.
        assertNull(HistoryFileUtil.dateRange(sequenceOf("h", "03/15/2026,x", "no date")))
    }

    @Test
    fun dateRangeReadsRowsOnly() {
        // The balance-sheet lines of an own export: a goal's target day is no covered day.
        val own = sequenceOf(
            "Timestamp (UTC),Description", "2024-02-08 18:19:24,Buy", "2024-03-01 09:00:00,Sell",
            "# balance sheet", "G;g1;House;50000;2035-01-01;networth", "# exported 2026-12-24",
        )
        assertEquals(LocalDate(2024, 2, 8) to LocalDate(2024, 3, 1), HistoryFileUtil.dateRange(own))
        // A statement whose row days are words: its print day is not what it covers.
        assertNull(HistoryFileUtil.dateRange(sequenceOf("Trade Republic", "02", "J\u00e4n.", "2025", "Erstellt am 2025-04-01 08:00")))
    }
}
