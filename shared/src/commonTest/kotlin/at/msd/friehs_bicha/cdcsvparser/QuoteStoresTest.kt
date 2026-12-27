package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStore
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.core.pushQuotes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
        override fun pushToCore(core: CoreService): Map<String, Double> {
            events += "core"
            return emptyMap()
        }
        override fun publish() {
            events += "publish"
        }
        override fun clear() = Unit
        override fun reread() = Unit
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

    /** A loaded library without a model holds nothing to price: the core rejects the push. */
    @Test
    fun quotesReachOnlyALiveCore() {
        val library = CoreService.isCoreInitialized
        val live = CoreService.isRunning
        try {
            CoreService.isCoreInitialized = true
            CoreService.isRunning = false
            val store = FakeStore("a", listOf("X")) { true }
            CoreService.pushQuotes(store)
            assertEquals(emptyList(), store.events)

            CoreService.isRunning = true
            CoreService.pushQuotes(store)
            assertEquals(listOf("core"), store.events)
        } finally {
            CoreService.isCoreInitialized = library
            CoreService.isRunning = live
        }
    }
}
