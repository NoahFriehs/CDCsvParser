package at.msd.friehs_bicha.cdcsvparser.ui.nav

/** The part of the back stack the bottom bar moves; [TopTab.OVERVIEW] always stays at its bottom. */
interface TabStack {
    /** A screen of [tab]'s graph is on the stack. */
    fun has(tab: TopTab): Boolean

    /** [tab]'s root is on the stack (not so when one of its screens was opened from another tab). */
    fun hasRoot(tab: TopTab): Boolean

    /** Closes everything above [tab]'s root; false = the root is not on the stack. */
    fun popToRoot(tab: TopTab): Boolean

    /** Closes [tab]'s graph and everything above it; [save] = kept for [open] to restore. */
    fun popTab(tab: TopTab, save: Boolean)

    /** Opens [tab] on top: its saved screens with [restore], else its root. */
    fun open(tab: TopTab, restore: Boolean)
}

/** What a tap on the bottom bar does to the back stack. */
object TabSwitch {

    /** [current] = the tab the shown screen belongs to. */
    fun select(stack: TabStack, tab: TopTab, current: TopTab) {
        if (tab != current) {
            leave(stack, current)
            if (tab != TopTab.OVERVIEW) stack.open(tab, restore = true)
        } else if (!stack.popToRoot(tab)) {
            // The screen was opened from another tab: there is no root to go back to.
            stack.popTab(tab, save = false)
            stack.open(tab, restore = false)
        }
    }

    /** Shows [tab]'s root, whatever was open in it before. */
    fun openRoot(stack: TabStack, tab: TopTab, current: TopTab) {
        leave(stack, current)
        if (tab == TopTab.OVERVIEW) stack.popToRoot(tab) else stack.open(tab, restore = false)
    }

    /**
     * Closes every tab above the Overview, the shown one first: a link into
     * another tab leaves two on the stack. A tab without its root is not
     * kept: it would come back as a lone screen.
     */
    private fun leave(stack: TabStack, current: TopTab) {
        for (tab in listOf(current) + TopTab.entries) {
            if (tab == TopTab.OVERVIEW) continue
            while (stack.has(tab)) stack.popTab(tab, save = stack.hasRoot(tab))
        }
    }
}
