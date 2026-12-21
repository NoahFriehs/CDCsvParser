package at.msd.friehs_bicha.cdcsvparser.util

/** A short message to the user from outside a screen, from any thread. */
interface UserNotices {
    fun show(text: String, long: Boolean = false)

    /** [textRes] = a string resource id. */
    fun show(textRes: Int, long: Boolean = false)
}

object UiMessages : UserNotices by AndroidNotices
