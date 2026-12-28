package at.msd.friehs_bicha.cdcsvparser.ui.platform

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.SecureFlagCounter
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import java.io.IOException
import java.util.WeakHashMap

/** Far above any export or statement. */
private const val MAX_PICK_BYTES = 100L * 1024 * 1024

/** The file behind [uri], read when the import asks for it. */
fun pickedFileOf(app: Context, uri: Uri) = PickedFile {
    // Before the read: a picked video would not fit the memory.
    val size = runCatching { app.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
    if (size > MAX_PICK_BYTES) throw IOException("a file of $size bytes")
    app.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: throw IOException("InputStream is null for Uri: $uri")
}

@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val app = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        onPicked(
            uris.map { pickedFileOf(app, it) },
        )
    }
    return { launcher.launch("*/*") }
}

@Composable
actual fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit {
    val app = LocalContext.current.applicationContext
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri: Uri? ->
        onTarget(
            uri?.let {
                object : SaveTarget {
                    override fun write(bytes: ByteArray) {
                        // "wt": plain "w" keeps the tail of a longer file it overwrites.
                        app.contentResolver.openOutputStream(it, "wt")?.use { out -> out.write(bytes) }
                            ?: throw IOException("no output stream")
                    }

                    override fun read(): ByteArray =
                        app.contentResolver.openInputStream(it)?.use { input -> input.readBytes() } ?: throw IOException("no input stream")
                }
            },
        )
    }
    return { name -> launcher.launch(name) }
}

@Composable
actual fun rememberNotificationAccess(onAnswer: () -> Unit): NotificationAccess {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswer() }
    return remember(context, launcher) {
        object : NotificationAccess {
            override fun enabled(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

            override fun ask(): Boolean {
                // Below API 33 the permission does not exist (always granted).
                if (Build.VERSION.SDK_INT < 33) return false
                val permission = Manifest.permission.POST_NOTIFICATIONS
                if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) return false
                launcher.launch(permission)
                return true
            }

            override fun openSettings() = context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
}

@Composable
actual fun rememberClipboard(): (label: String, text: String) -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        { label, text ->
            try {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
                true
            } catch (e: Exception) {
                FileLog.w("Clipboard", "Copying failed: $e")
                false
            }
        }
    }
}

@Composable
actual fun rememberMailSender(): (address: String) -> Unit {
    val context = LocalContext.current
    return { address ->
        val mail = Intent(Intent.ACTION_SEND).apply {
            type = "message/rfc822"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(address))
        }
        // No resolveActivity() gate: without a <queries> entry it returns null on
        // API 30+ even when a mail app exists; the chooser itself always resolves.
        context.startActivity(Intent.createChooser(mail, null))
    }
}

/** The system-wide animator scale at 0 ("remove animations") means no motion. */
@Composable
actual fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) <= 0f
    }
}

private val counters = WeakHashMap<Window, SecureFlagCounter>()

@Composable
actual fun SecureWhileShown() {
    val window = LocalActivity.current?.window ?: return
    val on = SecureScreens.enabled
    DisposableEffect(window, on) {
        if (!on) return@DisposableEffect onDispose {}
        val counter = counters.getOrPut(window) { SecureFlagCounter() }
        if (counter.acquire()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (counter.release()) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
