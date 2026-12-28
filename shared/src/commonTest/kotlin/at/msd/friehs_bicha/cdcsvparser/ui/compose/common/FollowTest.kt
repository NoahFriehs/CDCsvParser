package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class FollowTest {

    /** A pass publishes faster than the calculation runs: the figure must come before the pass ends. */
    @Test
    fun aSlowCalculationIsNotStartedOverByEachPublish() = runTest {
        val source = mutableStateOf(0)
        val done = mutableListOf<Int>()
        val job = launch {
            follow({ source.value }) {
                delay(1000)
                done += it
            }
        }
        repeat(10) {
            delay(400)
            source.value++
            Snapshot.sendApplyNotifications()
        }
        assertEquals(true, done.size >= 3, "finished while it went on: $done")
        delay(5000)
        assertEquals(10, done.last())
        job.cancel()
    }
}
