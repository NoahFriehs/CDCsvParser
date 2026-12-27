package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Files handed to the app from outside (Android's "Share" and "Open with"),
 * kept until the shell takes them: they can arrive before the first frame or
 * while an earlier pick still asks its question.
 */
object SharedFiles {
    private val offered = MutableStateFlow<List<PickedFile>>(emptyList())
    val files: StateFlow<List<PickedFile>> = offered.asStateFlow()

    fun offer(files: List<PickedFile>) {
        if (files.isNotEmpty()) offered.value += files
    }

    /** The waiting files, handed out once. */
    fun take(): List<PickedFile> {
        while (true) {
            val waiting = offered.value
            if (offered.compareAndSet(waiting, emptyList())) return waiting
        }
    }
}
