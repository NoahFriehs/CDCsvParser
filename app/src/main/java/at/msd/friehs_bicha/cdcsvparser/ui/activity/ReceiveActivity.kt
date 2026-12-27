package at.msd.friehs_bicha.cdcsvparser.ui.activity

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Takes the files another app shares or opens with this one and hands them
 * to the start screen, without a window of its own. In a task of its own:
 * the start screen would run inside the sender's task, and an app that was
 * started by such an intent would only come forward at the same one again,
 * without the file.
 */
class ReceiveActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = Intent(this, StartingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        SharedIntent.passOn(this, SharedIntent.filesOf(intent, packageName), start)
        startActivity(start)
        finish()
    }
}
