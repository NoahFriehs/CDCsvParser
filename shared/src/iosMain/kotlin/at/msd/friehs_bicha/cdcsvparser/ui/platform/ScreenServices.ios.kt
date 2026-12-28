package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.msd.friehs_bicha.cdcsvparser.alerting.IosAlerts
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.toNSData
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.io.IOException
import kotlinx.io.files.Path
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.writeToURL
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

/**
 * The open picker's delegate. UIKit holds it weakly: without this reference
 * it is collected before the user has chosen.
 */
private var openPicker: PickerDelegate? = null

private class PickerDelegate(private val onDone: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
        finish(didPickDocumentsAtURLs.filterIsInstance<NSURL>())

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = finish(emptyList())

    private fun finish(urls: List<NSURL>) {
        openPicker = null
        onDone(urls)
    }
}

private fun UIViewController.show(picker: UIDocumentPickerViewController, onDone: (List<NSURL>) -> Unit) {
    val delegate = PickerDelegate(onDone)
    openPicker = delegate
    picker.delegate = delegate
    presentViewController(picker, animated = true, completion = null)
}

private fun NSURL.filePath(): Path = Path(path ?: throw IOException("Not a file: $this"))

/** The picked files are copied into the app's temporary directory (emptied at the next start). */
@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit {
    val controller = LocalUIViewController.current
    val picked by rememberUpdatedState(onPicked)
    return {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
        picker.allowsMultipleSelection = true
        controller.show(picker) { urls -> picked(urls.map { url -> PickedFile { url.filePath().readBytes() } }) }
    }
}

/**
 * iOS asks where to put an existing file, not for a name: an empty one is
 * moved to the chosen place (a move leaves the app access to it) and
 * written there.
 */
@Composable
actual fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit {
    val controller = LocalUIViewController.current
    val target by rememberUpdatedState(onTarget)
    return { name ->
        val placeholder = Path(NSTemporaryDirectory(), name.replace('/', '-'))
        placeholder.writeText("")
        val picker = UIDocumentPickerViewController(
            forExportingURLs = listOf(NSURL.fileURLWithPath(placeholder.toString())),
            asCopy = false,
        )
        controller.show(picker) { urls -> target(urls.firstOrNull()?.let(::UrlTarget)) }
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class UrlTarget(private val url: NSURL) : SaveTarget {
    override fun write(bytes: ByteArray) = accessed {
        // In place: the app may write this file, not a second one beside it.
        if (!bytes.toNSData().writeToURL(url, options = 0uL, error = null)) throw IOException("The file could not be written")
    }

    override fun read(): ByteArray = accessed { url.filePath().readBytes() }

    private fun <T> accessed(block: () -> T): T {
        val scoped = url.startAccessingSecurityScopedResource()
        try {
            return block()
        } finally {
            if (scoped) url.stopAccessingSecurityScopedResource()
        }
    }
}

/** A new object per answer of the system, so a screen that remembered the old one asks again. */
@Composable
actual fun rememberNotificationAccess(onAnswer: () -> Unit): NotificationAccess {
    val answered by rememberUpdatedState(onAnswer)
    // Back from the system settings the answer can be another one.
    LifecycleResumeEffect(Unit) {
        IosAlerts.readPermission()
        onPauseOrDispose { }
    }
    val allowed = IosAlerts.allowed
    return remember(allowed) {
        object : NotificationAccess {
            override fun enabled(): Boolean = allowed
            override fun ask(): Boolean = IosAlerts.ask { answered() }
            override fun openSettings() = openUrl(UIApplicationOpenSettingsURLString)
        }
    }
}

private fun openUrl(text: String) {
    val url = NSURL.URLWithString(text) ?: return
    UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
}

@Composable
actual fun rememberClipboard(): (label: String, text: String) -> Boolean = remember {
    { _, text ->
        UIPasteboard.generalPasteboard.string = text
        true
    }
}

@Composable
actual fun rememberMailSender(): (address: String) -> Unit = remember { { address -> openUrl("mailto:$address") } }

@Composable
actual fun rememberReduceMotion(): Boolean = remember { UIAccessibilityIsReduceMotionEnabled() }

/** iOS cannot forbid screenshots; the app switcher's picture is covered. */
@Composable
actual fun SecureWhileShown() {
    val controller = LocalUIViewController.current
    val on = SecureScreens.enabled
    DisposableEffect(controller, on) {
        if (!on) return@DisposableEffect onDispose {}
        SwitcherCover.acquire(controller)
        onDispose { SwitcherCover.release() }
    }
}
