package at.msd.friehs_bicha.cdcsvparser.ui.activity

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** Files another app hands over ("Share", "Open with"). */
object SharedIntent {

    private const val EXTRA_SHARED = "shared"

    /**
     * The files of [intent]. Only another app's `content:` files: a path or an
     * address of this app's own ([ownPackage]) would make it read its private
     * files for whoever sent the intent.
     */
    fun filesOf(intent: Intent, ownPackage: String): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull()
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        else -> emptyList()
    }.filter { it.scheme == "content" && it.authority?.startsWith(ownPackage) == false }

    /** Hands [files] on with [to]: the right to read them ends with the activity that holds it. */
    fun passOn(files: List<Uri>, to: Intent) {
        if (files.isEmpty()) return
        to.clipData = ClipData.newRawUri(null, files.first()).apply { files.drop(1).forEach { addItem(ClipData.Item(it)) } }
        to.putExtra(EXTRA_SHARED, true)
        to.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The files [passOn] put into [intent], once. */
    fun take(intent: Intent): List<Uri> {
        if (!intent.hasExtra(EXTRA_SHARED)) return emptyList()
        intent.removeExtra(EXTRA_SHARED)
        val clip = intent.clipData ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
    }
}
