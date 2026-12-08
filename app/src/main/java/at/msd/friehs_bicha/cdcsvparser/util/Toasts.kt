package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * A toast from any thread: the cloud paths run on the cpp-core and IO
 * threads, which have no Looper - [Toast.makeText] throws there.
 */
object Toasts {
    fun show(context: Context, text: CharSequence, duration: Int = Toast.LENGTH_SHORT) {
        val app = context.applicationContext
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(app, text, duration).show()
        } else {
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, text, duration).show() }
        }
    }

    fun show(context: Context, textRes: Int, duration: Int = Toast.LENGTH_SHORT) =
        show(context, context.getString(textRes), duration)
}
