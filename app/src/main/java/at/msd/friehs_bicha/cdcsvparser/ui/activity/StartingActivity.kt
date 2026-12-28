package at.msd.friehs_bicha.cdcsvparser.ui.activity

import android.net.Uri
import at.msd.friehs_bicha.cdcsvparser.App

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import at.msd.friehs_bicha.cdcsvparser.MainActivity
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import at.msd.friehs_bicha.cdcsvparser.util.Benchmarker
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import at.msd.friehs_bicha.cdcsvparser.util.EdgeToEdge

/**
 * Activity for the starting page/ splash screen
 */
class StartingActivity : ComponentActivity() {

    /** The files another app shared or opened with this one. */
    private var shared: List<Uri> = emptyList()

    /** The core surface this activity drives. */
    private val core: CoreSource = Core

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_starting)
        EdgeToEdge.enable(this, findViewById(android.R.id.content))
        // Once per tap: a rotation and the recent apps deliver the same intent again.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) {
            RequestedScreen.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_SCREEN) }?.let(ScreenRequest::open)
            shared = SharedIntent.take(intent, packageName)
        }
        // Turned while the start screen shows: the intent was read already.
        savedInstanceState?.getStringArrayList(STATE_SHARED)?.let { files -> shared = files.map(Uri::parse) }

        if (StartupPrefs.fastStartEnabled ||
            !StartupPrefs.isFirstStart
        ) {
            return fastStart()
        }

        val intent = determineNextActivity()

        lifecycleScope.launch {
            delay(1000)
            startActivity(intent)
            finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (shared.isNotEmpty()) outState.putStringArrayList(STATE_SHARED, shared.mapTo(ArrayList()) { it.toString() })
    }

    /**
     * Always the single-activity host: it shows the login screen itself when
     * the user is not signed in.
     */
    private fun determineNextActivity(): Intent = Intent(this, MainActivity::class.java)
        // A host that is still open comes forward as it is, no second one on top of it.
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .also { SharedIntent.passOn(this, shared, it) }

    companion object {
        /** A [RequestedScreen]'s name: where a tapped notification leads. */
        const val EXTRA_SCREEN = "screen"
        private const val STATE_SHARED = "shared"
    }

    private fun fastStart() {
        // Fast start: the last parse is shown directly. The C++ core loads
        // its own persisted state (the core saves it after every parse) and
        // posts it as the first leg.
        val isLocal = AppStart.localModel() && AppStart.claim()
        if (isLocal) {
            Benchmarker.start()
            // No settings writes: the C++ core is the only compute path
            // (the core-mode setting is retired).
            core.fastStart()
        }

        val intent = determineNextActivity()

        if (isLocal) intent.putExtra("fastStart", true)

        FileLog.d("StartingActivity", "Quick start, local model: $isLocal")

        lifecycleScope.launch {
            delay(1000)
            startActivity(intent)
            finish()
        }
    }
}
