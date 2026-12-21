package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStore
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The background pass treats every quote store alike: refresh, push, publish. */
class QuoteStoresTest {

    private class FakeStore(
        override val name: String,
        private val symbols: List<String>,
        private val result: () -> Boolean,
    ) : QuoteStore {
        val events = mutableListOf<String>()
        override fun passSymbols() = symbols
        override fun refreshSync(symbols: List<String>): Boolean {
            events += "refresh $symbols"
            return result()
        }
        override fun pushToCore(core: CoreService): Map<String, Double> = emptyMap()
        override fun publish() {
            events += "publish"
        }
        override fun clear() = Unit
    }

    @Test
    fun aChangedStoreIsPushedBeforeItPublishes() {
        val store = FakeStore("a", listOf("X")) { true }
        val changed = QuoteStores.refreshAll(listOf(store)) { store.events += "push" }
        assertTrue(changed)
        assertEquals(listOf("refresh [X]", "push", "publish"), store.events)
    }

    @Test
    fun anUnchangedStoreIsNeitherPushedNorPublished() {
        val store = FakeStore("a", listOf("X")) { false }
        val changed = QuoteStores.refreshAll(listOf(store)) { store.events += "push" }
        assertFalse(changed)
        assertEquals(listOf("refresh [X]"), store.events)
    }

    @Test
    fun aStoreWithoutSymbolsIsSkipped() {
        val store = FakeStore("a", emptyList()) { true }
        assertFalse(QuoteStores.refreshAll(listOf(store)) { store.events += "push" })
        assertTrue(store.events.isEmpty())
    }

    @Test
    fun aFailingStoreDoesNotStopTheNextOne() {
        val failing = FakeStore("a", listOf("X")) { error("network") }
        val healthy = FakeStore("b", listOf("Y")) { true }
        val pushed = mutableListOf<String>()
        val changed = QuoteStores.refreshAll(listOf(failing, healthy)) { pushed += it.name }
        assertTrue(changed)
        assertEquals(listOf("b"), pushed)
    }
}
