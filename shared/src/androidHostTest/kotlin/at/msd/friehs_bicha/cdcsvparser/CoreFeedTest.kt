package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoreFeedTest {

    @Test
    fun valueIsNullBeforeTheFirstPostThenTheLatest() {
        val feed = CoreFeed<String>()
        assertNull(feed.value)
        feed.post("a")
        feed.post("b")
        assertEquals("b", feed.value)
    }

    @Test
    fun equalPostsAreSeparateEvents() = runBlocking {
        // A re-import of the same file posts an equal result; the screen must still see it.
        val feed = CoreFeed<String>()
        val seen = mutableListOf<String>()
        val job = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            feed.values.collect { seen += it }
        }
        feed.post("same")
        feed.post("same")
        job.cancel()
        assertEquals(listOf("same", "same"), seen)
    }

    @Test
    fun aNewCollectorGetsOnlyTheLatestPost() = runBlocking {
        val feed = CoreFeed<Int>()
        feed.post(1)
        feed.post(2)
        val seen = mutableListOf<Int>()
        val job = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            feed.values.collect { seen += it }
        }
        job.cancel()
        assertEquals(listOf(2), seen)
    }
}
