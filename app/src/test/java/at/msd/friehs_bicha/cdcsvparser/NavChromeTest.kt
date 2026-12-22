package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cdcsvparser
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_notifications
import at.msd.friehs_bicha.cdcsvparser.shared.resources.title_transaction
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsPage
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AlertsRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.LoginRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.NavChrome
import at.msd.friehs_bicha.cdcsvparser.ui.nav.OverviewRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.SettingsPageRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.SettingsRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.SignUpRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TransactionDetailRoute
import at.msd.friehs_bicha.cdcsvparser.ui.nav.settingsPageOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavChromeTest {

    @Test
    fun everyTabRootHasTheTabLabelAsTitle() {
        TopTab.entries.forEach { tab ->
            assertEquals(tab.name, tab.label, NavChrome.titleFor(tab.root::class))
        }
    }

    @Test
    fun noDestinationFallsBackToTheAppName() {
        NavChrome.titles.forEach { (route, title) ->
            assertNotEquals(route.simpleName, Res.string.cdcsvparser, title)
        }
        assertEquals(Res.string.settings, NavChrome.titleFor(SettingsRoute::class))
        assertEquals(Res.string.title_transaction, NavChrome.titleFor(TransactionDetailRoute::class))
    }

    @Test
    fun settingsCategoriesResolveTheirPage() {
        SettingsPage.entries.forEach { assertEquals(it, settingsPageOf(it.name)) }
        assertNull(settingsPageOf("NOPE"))
        // The alerts screen is the Notifications category.
        assertEquals(Res.string.settings_page_notifications, NavChrome.titleFor(AlertsRoute::class))
        assertEquals(Res.string.settings, NavChrome.titleFor(SettingsPageRoute::class))
    }

    @Test
    fun unknownRouteFallsBackToTheAppName() {
        assertEquals(Res.string.cdcsvparser, NavChrome.titleFor(null))
        assertEquals(Res.string.cdcsvparser, NavChrome.titleFor(String::class))
    }

    @Test
    fun bottomBarHiddenOnlyOnTheSignInFlows() {
        assertFalse(NavChrome.showsBottomBar(LoginRoute::class))
        assertFalse(NavChrome.showsBottomBar(SignUpRoute::class))
        assertTrue(NavChrome.showsBottomBar(OverviewRoute::class))
        assertTrue(NavChrome.showsBottomBar(TransactionDetailRoute::class))
        assertFalse(NavChrome.showsPrivacyToggle(LoginRoute::class))
        assertFalse(NavChrome.showsPrivacyToggle(SignUpRoute::class))
        assertTrue(NavChrome.showsPrivacyToggle(OverviewRoute::class))
    }

    @Test
    fun tabsAreDistinctGraphsAndRoots() {
        assertEquals(4, TopTab.entries.map { it.graph }.toSet().size)
        assertEquals(4, TopTab.entries.map { it.root }.toSet().size)
    }
}
