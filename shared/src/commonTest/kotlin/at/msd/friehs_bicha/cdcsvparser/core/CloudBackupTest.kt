package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
    fun aSaveThatWaitedThroughAWipeDoesNotRun() = runBlocking {
        val otherSave = CompletableDeferred<Unit>()
        launch(start = CoroutineStart.UNDISPATCHED) { CloudBackup.exclusive { otherSave.await() } }
        val epoch = WipeEpoch.currentData()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { CloudBackup.exclusiveUnlessWiped(epoch) { "uploaded" } }
        WipeEpoch.bumpData()
        otherSave.complete(Unit)
        assertEquals(null, waiting.await())
        assertEquals("uploaded", CloudBackup.exclusiveUnlessWiped(WipeEpoch.currentData()) { "uploaded" })
    }

    @Test
    fun rowsAddedWithoutAnUploadLeaveTheBackupWaiting() {
        assertEquals(CloudBackup.State.WAITING, CloudBackup.afterLocalChange(CloudBackup.State.CURRENT))
        // An open question or a failure says more than "waiting".
        assertEquals(CloudBackup.State.ASK, CloudBackup.afterLocalChange(CloudBackup.State.ASK))
        assertEquals(CloudBackup.State.FAILED, CloudBackup.afterLocalChange(CloudBackup.State.FAILED))
    }

    @Test
    fun aBackupThatDoesNotFitSaysSo() {
        assertEquals(CloudBackup.State.TOO_LARGE, CloudBackup.stateAfter(CloudSaveResult.TOO_LARGE))
        assertEquals(CloudBackup.State.TOO_LARGE, CloudBackup.afterLocalChange(CloudBackup.State.TOO_LARGE))
        assertEquals(CloudBackup.State.CURRENT, CloudBackup.stateAfter(CloudSaveResult.WRITTEN))
        assertEquals(null, CloudBackup.stateAfter(CloudSaveResult.WIPED))
    }

    @Test
    fun filesJoinALoadedBackupUnlessOneIsAWholeModel() {
        val types = mapOf("a.csv" to AppType.Kraken, "b.csv" to AppType.CurveCard, "own.csv" to AppType.OwnExport)
        assertEquals(listOf("a.csv", "b.csv"), CloudBackup.filesToAdd(listOf("a.csv", "b.csv")) { types[it] })
        assertEquals(null, CloudBackup.filesToAdd(listOf("own.csv", "a.csv")) { types[it] })
    }
}
