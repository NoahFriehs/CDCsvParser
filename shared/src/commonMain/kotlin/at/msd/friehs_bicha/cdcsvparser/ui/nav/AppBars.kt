package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.navigation.NavBackStackEntry
import androidx.navigation.toRoute
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_action
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_account_tree_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_file_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.navigate_up
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import kotlin.reflect.KClass
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The shell's top bar: the destination's title, up ([onUp]; null = nowhere to go)
 * and the actions of the screen on show. [largeTitle] = the position detail's
 * title, which collapses as its list scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTopBar(
    routeClass: KClass<*>?,
    entry: NavBackStackEntry?,
    /** The open position's name; null = the route's own title. */
    positionTitle: String?,
    largeTitle: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    onUp: (() -> Unit)?,
    onPickFile: () -> Unit,
    /** Opens the money-flow diagram of Flows; null = no bank data to draw. */
    onSankey: (() -> Unit)?,
) {
    val barTitle: @Composable () -> Unit = {
        // A position names itself (the coin or the fund), a settings page its category.
        val settingsPage = entry?.takeIf { routeClass == SettingsPageRoute::class }
            ?.let { settingsPageOf(it.toRoute<SettingsPageRoute>().page) }
        val override = positionTitle.takeIf { routeClass == AssetsFilterRoute::class }
            ?: settingsPage?.let { stringResource(it.title) }
            ?: entry?.takeIf { routeClass == DrillRowsRoute::class }?.toRoute<DrillRowsRoute>()?.label
        Text(override ?: stringResource(NavChrome.titleFor(routeClass)), maxLines = 1)
    }
    val barNavigation: @Composable () -> Unit = {
        onUp?.let { up ->
            HintIconButton(stringResource(Res.string.navigate_up), onClick = up) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(Res.string.navigate_up),
                )
            }
        }
    }
    val barActions: @Composable RowScope.() -> Unit = {
        if (NavChrome.showsPrivacyToggle(routeClass)) PrivacyToggle()
        if (routeClass == OverviewRoute::class) {
            HintIconButton(stringResource(Res.string.upload_file), onClick = onPickFile) {
                Icon(painterResource(Res.drawable.ic_file_open_24), contentDescription = stringResource(Res.string.upload_file))
            }
        }
        if (routeClass == FlowsRoute::class && onSankey != null) {
            HintIconButton(stringResource(Res.string.flows_sankey_action), onClick = onSankey) {
                Icon(
                    painterResource(Res.drawable.ic_account_tree_24),
                    contentDescription = stringResource(Res.string.flows_sankey_action),
                )
            }
        }
    }
    if (largeTitle) {
        LargeTopAppBar(
            title = barTitle,
            navigationIcon = barNavigation,
            actions = barActions,
            windowInsets = WindowInsets(0),
            scrollBehavior = scrollBehavior,
        )
    } else {
        TopAppBar(
            windowInsets = WindowInsets(0),
            title = barTitle,
            navigationIcon = barNavigation,
            actions = barActions,
        )
    }
}

/** The bottom bar of the four tabs. */
@Composable
internal fun AppBottomBar(currentTab: TopTab, onSelect: (TopTab) -> Unit) {
    NavigationBar(windowInsets = WindowInsets(0)) {
        TopTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == currentTab,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}

/** The four tabs beside the content, where the window is wide. */
@Composable
internal fun AppRail(currentTab: TopTab, onSelect: (TopTab) -> Unit) {
    NavigationRail(windowInsets = WindowInsets(0)) {
        TopTab.entries.forEach { tab ->
            NavigationRailItem(
                selected = tab == currentTab,
                onClick = { onSelect(tab) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
            )
        }
    }
}
