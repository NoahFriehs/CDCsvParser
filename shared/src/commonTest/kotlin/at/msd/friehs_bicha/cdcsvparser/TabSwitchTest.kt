package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.nav.TabStack
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TabSwitch
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import kotlin.test.Test
import kotlin.test.assertEquals

/** Where a tap on the bottom bar lands, over a back stack that behaves like the NavController's. */
class TabSwitchTest {

    private class FakeStack : TabStack {
        /** (tab, screen); a null screen = the tab's graph entry, a null tab = a screen outside the graphs. */
        val entries = mutableListOf<Pair<TopTab?, String?>>(TopTab.OVERVIEW to null, TopTab.OVERVIEW to ROOT)
        private val saved = HashMap<TopTab, List<Pair<TopTab?, String?>>>()

        /** A link: a graph that is not open yet comes without its root. */
        fun link(tab: TopTab?, screen: String) {
            if (tab != null && !has(tab)) entries += tab to null
            entries += tab to screen
        }

        override fun has(tab: TopTab) = entries.any { it.first == tab }
        override fun hasRoot(tab: TopTab) = (tab to ROOT) in entries
        override fun popToRoot(tab: TopTab): Boolean {
            val at = entries.lastIndexOf(tab to ROOT)
            if (at < 0) return false
            while (entries.size > at + 1) entries.removeAt(entries.lastIndex)
            return true
        }

        override fun popTab(tab: TopTab, save: Boolean) {
            val at = entries.lastIndexOf(tab to null)
            if (at < 0) return
            if (save) saved[tab] = entries.drop(at)
            while (entries.size > at) entries.removeAt(entries.lastIndex)
        }

        override fun open(tab: TopTab, restore: Boolean) {
            entries += saved.remove(tab)?.takeIf { restore } ?: listOf(tab to null, tab to ROOT)
        }

        val shown get() = entries.last()
        val graphs get() = entries.filter { it.second == null }.map { it.first }
    }

    @Test
    fun theSelectedTabOpensItsRootWhenItsScreenCameFromAnotherTab() {
        val stack = FakeStack()
        stack.link(TopTab.HOLDINGS, "position")
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.HOLDINGS)
        assertEquals(TopTab.HOLDINGS to ROOT, stack.shown)
        assertEquals(listOf<TopTab?>(TopTab.OVERVIEW, TopTab.HOLDINGS), stack.graphs)
    }

    @Test
    fun aScreenOpenedFromAnotherTabIsNotWhatTheTabComesBackWith() {
        val stack = FakeStack()
        stack.link(TopTab.HOLDINGS, "position")
        TabSwitch.select(stack, TopTab.ACTIVITY, current = TopTab.HOLDINGS)
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.ACTIVITY)
        assertEquals(TopTab.HOLDINGS to ROOT, stack.shown)
    }

    @Test
    fun overviewShowsAtOnceFromALinkInsideAnotherTab() {
        val stack = FakeStack()
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.OVERVIEW)
        stack.link(TopTab.MORE, "spending")
        TabSwitch.select(stack, TopTab.OVERVIEW, current = TopTab.MORE)
        assertEquals(TopTab.OVERVIEW to ROOT, stack.shown)
    }

    @Test
    fun aTabNeverStacksASecondGraphOfItself() {
        val stack = FakeStack()
        TabSwitch.select(stack, TopTab.ACTIVITY, current = TopTab.OVERVIEW)
        stack.link(null, "transaction")
        stack.link(TopTab.MORE, "manual")
        TabSwitch.select(stack, TopTab.ACTIVITY, current = TopTab.MORE)
        assertEquals(listOf<TopTab?>(TopTab.OVERVIEW, TopTab.ACTIVITY), stack.graphs)
        // The tab comes back where it was left.
        assertEquals(null to "transaction", stack.shown)
    }

    @Test
    fun seeAllOpensTheListNotTheLastPosition() {
        val stack = FakeStack()
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.OVERVIEW)
        stack.link(TopTab.HOLDINGS, "position")
        TabSwitch.select(stack, TopTab.OVERVIEW, current = TopTab.HOLDINGS)
        TabSwitch.openRoot(stack, TopTab.HOLDINGS, current = TopTab.OVERVIEW)
        assertEquals(TopTab.HOLDINGS to ROOT, stack.shown)
    }

    @Test
    fun aTabKeepsItsOpenScreenOverASwitch() {
        val stack = FakeStack()
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.OVERVIEW)
        stack.link(TopTab.HOLDINGS, "position")
        TabSwitch.select(stack, TopTab.MORE, current = TopTab.HOLDINGS)
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.MORE)
        assertEquals(TopTab.HOLDINGS to "position", stack.shown)
        TabSwitch.select(stack, TopTab.HOLDINGS, current = TopTab.HOLDINGS)
        assertEquals(TopTab.HOLDINGS to ROOT, stack.shown)
    }

    private companion object {
        const val ROOT = "root"
    }
}
