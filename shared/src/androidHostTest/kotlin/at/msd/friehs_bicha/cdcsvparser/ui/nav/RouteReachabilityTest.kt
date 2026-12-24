package at.msd.friehs_bicha.cdcsvparser.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every screen must have its own way in: reachable from a tab or the app
 * shell through screens that are always there. A path through a screen that
 * exists only for one piece of the user's data (a transaction, a wallet)
 * does not count - with no such data the screen would be unreachable
 * (e.g. a list screen whose only link sits in the detail of one of its rows).
 *
 * Reads the navigation sources: the routes from `Routes.kt`, the edges from
 * the `navigate(...)` calls in `AppNavHost.kt`, each attributed to the
 * `composable<...>` block it sits in (calls before the first block = the
 * shell: tabs, top-bar actions, start-up).
 */
class RouteReachabilityTest {

    private val navDir = File("src/commonMain/kotlin/at/msd/friehs_bicha/cdcsvparser/ui/nav")
    private val sourceRoots = listOf(File("src"), File("../app/src/main/java"))

    /**
     * Screens opened for one item of the user's data. A route lands here
     * only deliberately: whatever it leads to needs another way in.
     */
    private val dataRoutes = setOf("TransactionDetailRoute", "AssetsFilterRoute", "DrillRowsRoute")

    private val shell = "<shell>"

    private fun routes(): Set<String> {
        val text = File(navDir, "Routes.kt").readText()
        return Regex("""(?:object|data class)\s+(\w+(?:Route|Tab))\b""").findAll(text).map { it.groupValues[1] }.toSet()
    }

    /** (from, to) for every navigate call; from = the enclosing composable route or the shell. */
    private fun edges(): List<Pair<String, String>> {
        val lines = File(navDir, "AppNavHost.kt").readLines()
        val composable = Regex("""composable<(\w+)>""")
        val navigation = Regex("""navigation<(\w+)>\(startDestination\s*=\s*(\w+)\)""")
        val navigate = Regex("""navigate\((\w+)""")
        val out = ArrayList<Pair<String, String>>()
        var context = shell
        for (line in lines) {
            composable.find(line)?.let { context = it.groupValues[1] }
            navigation.find(line)?.let {
                // A tab's graph opens on its start destination.
                out.add(shell to it.groupValues[1])
                out.add(it.groupValues[1] to it.groupValues[2])
            }
            navigate.findAll(line).forEach { out.add(context to it.groupValues[1]) }
        }
        return out
    }

    @Test
    fun everyScreenIsReachableWithoutGoingThroughUserData() {
        val routes = routes()
        val edges = edges()
        val reached = HashSet<String>()
        val queue = ArrayDeque(listOf(shell))
        while (queue.isNotEmpty()) {
            val from = queue.removeFirst()
            if (from in dataRoutes) continue // its exits need the data
            for ((a, b) in edges) if (a == from && reached.add(b)) queue.add(b)
        }
        val unreachable = routes - reached - dataRoutes
        assertTrue(
            "Screens without their own way in (add a menu entry / tab action, not only a link from a data screen): $unreachable",
            unreachable.isEmpty(),
        )
    }

    @Test
    fun everyHostedScreenIsAKnownRoute() {
        // A route type declared outside Routes.kt would be invisible to the reachability check.
        val host = File(navDir, "AppNavHost.kt").readText()
        val hosted = Regex("""(?:composable|navigation)<(\w+)>""").findAll(host).map { it.groupValues[1] }.toSet()
        assertTrue(hosted.size > 20)
        assertEquals(emptySet<String>(), hosted - routes())
    }

    @Test
    fun theDataRouteListOnlyNamesRealRoutes() {
        assertEquals(emptySet<String>(), dataRoutes - routes())
    }

    @Test
    fun theCheckSeesTheGraph() {
        // Guards the parser: a refactor that renames the blocks must not
        // turn this into a test that checks nothing.
        val edges = edges()
        assertTrue(edges.size > 20)
        assertTrue(("MoreRoute" to "ManualRoute") in edges)
        assertTrue(("TransactionDetailRoute" to "ManualRoute") in edges)
        // A figure's rows open in the More stack, so Back returns to the figure.
        assertTrue(("TaxRoute" to "DrillRowsRoute") in edges)
        assertTrue(("IncomeRoute" to "DrillRowsRoute") in edges)
    }

    @Test
    fun netWorthOpensWithoutAHeadlineAndKeepsItsTab() {
        // The Overview's card needs a figure: with only a card export there is none.
        assertTrue(("MoreRoute" to "NetWorthRoute") in edges())
        // Inside a tab's graph the screen would select that tab, wherever it was opened.
        var graph: String? = null
        val graphOf = HashMap<String, String?>()
        for (line in File(navDir, "AppNavHost.kt").readLines()) {
            val indent = line.length - line.trimStart().length
            Regex("""navigation<(\w+)>""").find(line)?.let { graph = it.groupValues[1]; graphIndent = indent }
            if (graph != null && line.trim() == "}" && indent == graphIndent) graph = null
            Regex("""composable<(\w+)>""").find(line)?.let { graphOf[it.groupValues[1]] = graph }
        }
        assertEquals("MoreTab", graphOf["TaxRoute"])
        assertTrue("NetWorthRoute" in graphOf && "FireRoute" in graphOf)
        assertEquals(null, graphOf["NetWorthRoute"])
        assertEquals(null, graphOf["FireRoute"])
    }

    private var graphIndent = 0

    @Test
    fun navigationStaysInTheHost() {
        // A navigate call elsewhere would be invisible to the reachability check.
        val outside = sourceRoots.onEach { assertTrue("$it", it.isDirectory) }.flatMap { it.walkTopDown() }
            .filter { it.isFile && it.extension == "kt" && it.name !in setOf("AppNavHost.kt", "RouteReachabilityTest.kt") }
            .filter { file -> file.readLines().any { "navController.navigate(" in it || Regex("""\.navigate\(\w+Route""").containsMatchIn(it) } }
            .map { it.name }
            .toList()
        assertEquals(emptyList<String>(), outside)
    }
}
