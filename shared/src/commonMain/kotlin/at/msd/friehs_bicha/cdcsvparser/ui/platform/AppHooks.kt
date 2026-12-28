package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.runtime.Composable
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import kotlin.concurrent.Volatile

// What only the platform's app has; it registers these at start.

/** The home-screen widgets that mirror the app's figures. */
interface HomeWidgets {
    /** The Overview's figures settled: [spark] = the tracked value per day, oldest first. */
    fun heroChanged(summary: SummaryDelta, spark: List<Double>)

    /** The month's figures may have moved. */
    fun monthChanged()

    /** The model's last file is gone: the figures of it must not stay. */
    fun modelEmptied()

    /** A setting the widgets read when they draw changed. */
    suspend fun redraw()

    companion object {
        /** Days of a sparkline. */
        const val SPARK_DAYS = 30
    }
}

/** null = no widgets on this platform. */
@Volatile
var homeWidgets: HomeWidgets? = null

/** The connected-sources settings page; null = none on this platform (its entry is hidden). */
@Volatile
var connectedSourcesPage: (@Composable () -> Unit)? = null

/** Runs the background price pass at once; null = not offered. */
@Volatile
var runPriceCheckNow: (() -> Unit)? = null

/** The commit and its day, "019dd1ac 2026-12-28"; "dev" = built while working on it, "" = the platform does not say. */
@Volatile
var buildName: String = ""

/** A development build shows its diagnostic switches. */
@Volatile
var isDebugBuild: Boolean = false
