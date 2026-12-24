package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import kotlin.test.Test
import kotlin.test.assertEquals

class CloudBackupTest {

    @Test
    fun aBackupThisDeviceLoadedOrWroteIsReplaced() {
        assertEquals(true, CloudBackup.mayReplace("r2", known = listOf("r1", "r2")))
        assertEquals(true, CloudBackup.mayReplace(null, known = emptyList()))
        // One from before revisions existed, after it was loaded here.
        assertEquals(true, CloudBackup.mayReplace("", known = listOf("")))
    }

    @Test
    fun aBackupFromElsewhereIsNot() {
        assertEquals(false, CloudBackup.mayReplace("other", known = listOf("r1")))
        assertEquals(false, CloudBackup.mayReplace("other", known = emptyList()))
        assertEquals(false, CloudBackup.mayReplace("", known = emptyList()))
    }

    @Test
    fun filesJoinALoadedBackupUnlessOneIsAWholeModel() {
        val types = mapOf("a.csv" to AppType.Kraken, "b.csv" to AppType.CurveCard, "own.csv" to AppType.OwnExport)
        assertEquals(listOf("a.csv", "b.csv"), CloudBackup.filesToAdd(listOf("a.csv", "b.csv")) { types[it] })
        assertEquals(null, CloudBackup.filesToAdd(listOf("own.csv", "a.csv")) { types[it] })
    }
}
