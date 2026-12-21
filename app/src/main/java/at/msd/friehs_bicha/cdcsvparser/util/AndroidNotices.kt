package at.msd.friehs_bicha.cdcsvparser.util

import android.widget.Toast
import at.msd.friehs_bicha.cdcsvparser.App

/** [UserNotices] = a toast. */
object AndroidNotices : UserNotices {
    override fun show(text: String, long: Boolean) =
        Toasts.show(App.instance, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)

    override fun show(textRes: Int, long: Boolean) =
        Toasts.show(App.instance, textRes, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT)
}
