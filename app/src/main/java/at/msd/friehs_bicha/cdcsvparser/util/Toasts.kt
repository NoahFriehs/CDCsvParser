package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * A toast from any thread: the cloud paths run on the cpp-core and IO
 * threads, which have no Looper - [Toast.makeText] throws there.
 */
object Toasts {
    // Shared texts resolve asynchronously; the toast follows once the text is read.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun show(context: Context, text: CharSequence, duration: Int = Toast.LENGTH_SHORT) {
        val app = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(app, text, duration).show()
        } else {
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, text, duration).show() }
        }
    }

    fun show(context: Context, text: StringResource, duration: Int = Toast.LENGTH_SHORT) {
        val app = context.applicationContext
        scope.launch { show(app, getString(text), duration) }
    }
}
