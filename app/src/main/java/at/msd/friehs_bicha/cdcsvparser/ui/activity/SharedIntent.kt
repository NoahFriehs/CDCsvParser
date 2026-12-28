package at.msd.friehs_bicha.cdcsvparser.ui.activity

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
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
    }.filter { fromAnotherApp(it.scheme, it.authority, ownPackage) }

    /** The user an authority can carry in front ("0@name") does not hide whose it is. */
    internal fun fromAnotherApp(scheme: String?, authority: String?, ownPackage: String): Boolean =
        scheme == "content" && authority?.substringAfterLast('@')?.startsWith(ownPackage) == false

    /**
     * Hands [files] on with [to]: the right to read them ends with the
     * activity that holds it. Only a file [context] can read is granted on:
     * one that came without that right would make the start itself throw. It
     * goes along all the same, so its failed read is told like any other.
     */
    fun passOn(context: Context, files: List<Uri>, to: Intent) {
        if (files.isEmpty()) return
        to.putStringArrayListExtra(EXTRA_SHARED, files.mapTo(ArrayList()) { it.toString() })
        val readable = files.filter {
            context.checkUriPermission(it, Process.myPid(), Process.myUid(), Intent.FLAG_GRANT_READ_URI_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        }
        if (readable.isEmpty()) return
        to.clipData = ClipData.newRawUri(null, readable.first()).apply { readable.drop(1).forEach { addItem(ClipData.Item(it)) } }
        to.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The files [passOn] put into [intent], once. Checked again: any app can start the start screen with a list of its own. */
    fun take(intent: Intent, ownPackage: String): List<Uri> {
        val files = intent.getStringArrayListExtra(EXTRA_SHARED) ?: return emptyList()
        intent.removeExtra(EXTRA_SHARED)
        return files.map(Uri::parse).filter { fromAnotherApp(it.scheme, it.authority, ownPackage) }
    }
}
