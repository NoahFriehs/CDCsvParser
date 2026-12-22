package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.filter

/**
 * A tap on the bottom-bar tab that is already selected: its root scrolls
 * back to the top (the platform convention, after the pop to the root).
 */
object TabReselect {
    private val taps = MutableSharedFlow<TopTab>(extraBufferCapacity = 1)
    val events: SharedFlow<TopTab> = taps

    fun fire(tab: TopTab) {
        taps.tryEmit(tab)
    }
}

@Composable
fun ScrollToTopOnReselect(tab: TopTab, state: ScrollState) {
    LaunchedEffect(tab, state) {
        TabReselect.events.filter { it == tab }.collect { state.animateScrollTo(0) }
    }
}

@Composable
fun ScrollToTopOnReselect(tab: TopTab, state: LazyListState) {
    LaunchedEffect(tab, state) {
        TabReselect.events.filter { it == tab }.collect { state.animateScrollToItem(0) }
    }
}
