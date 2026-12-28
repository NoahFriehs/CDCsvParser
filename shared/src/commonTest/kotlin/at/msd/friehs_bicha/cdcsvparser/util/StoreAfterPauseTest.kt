package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class StoreAfterPauseTest {

    @Test
    fun aTypedKeyIsWrittenOnce() = runTest {
        val written = mutableListOf<String>()
        val store = StoreAfterPause(this)
        "sk-abc".indices.forEach { i -> store.later { written += "sk-abc".take(i + 1) } }
        assertEquals(emptyList(), written)
        advanceUntilIdle()
        assertEquals(listOf("sk-abc"), written)
    }

    @Test
    fun whatWaitsIsWrittenBeforeItIsReadAndNotAgain() = runTest {
        val written = mutableListOf<String>()
        val store = StoreAfterPause(this)
        store.later { written += "a" }
        store.flush()
        assertEquals(listOf("a"), written)
        store.later { written += "b" }
        store.drop()
        advanceUntilIdle()
        assertEquals(listOf("a"), written)
    }
}
