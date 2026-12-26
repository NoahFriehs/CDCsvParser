package at.msd.friehs_bicha.cdcsvparser.ui.nav

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The screens something outside the app's own navigation can ask for. */
enum class RequestedScreen(internal val route: Any) {
    SPENDING(SpendingRoute),
    FLOWS(FlowsRoute),
    NET_WORTH(NetWorthRoute),
}

/**
 * A screen asked for from outside (a tapped notification). Kept until the
 * shell shows it: the tap can come before the first frame.
 */
object ScreenRequest {
    private val requested = MutableStateFlow<RequestedScreen?>(null)
    val screen: StateFlow<RequestedScreen?> = requested.asStateFlow()

    fun open(screen: RequestedScreen) {
        requested.value = screen
    }

    fun done(screen: RequestedScreen) {
        requested.compareAndSet(screen, null)
    }
}
