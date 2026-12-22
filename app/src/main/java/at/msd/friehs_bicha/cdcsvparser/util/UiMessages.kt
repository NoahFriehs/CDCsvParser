package at.msd.friehs_bicha.cdcsvparser.util

import org.jetbrains.compose.resources.StringResource

/** A short message to the user from outside a screen, from any thread. */
interface UserNotices {
    fun show(text: String, long: Boolean = false)

    fun show(text: StringResource, long: Boolean = false)
}

object UiMessages : UserNotices by AndroidNotices
