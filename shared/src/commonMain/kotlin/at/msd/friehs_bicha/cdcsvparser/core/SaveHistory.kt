package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Earlier states of the save on this device. What the user entered by hand has
 * no other source, and a save that reads well can still be wrong: a deletion
 * by mistake, a fault of an update. [KEPT] sets of the three files, one a
 * week and one before a build changes the format, taken before the first load
 * of a process and kept only when that load worked; a process that stays open
 * makes the weekly one itself ([keepWhileOpen]). Core thread.
 */
object SaveHistory {
    private const val TAG = "SaveHistory"
    private const val HOME = "save_history"
    private const val ABOUT = "about.json"
    private const val STAGED = "new"
    internal const val KEPT = 4
    internal const val EVERY_MS = 7 * 24 * 60 * 60 * 1000L

    /** The save's files, and the settings that say which files the model was read from. */
    private val files = listOf("wallets", "cardWallets", "state")
    private val modelSettings = setOf(
        PreferenceHelper.MODEL_FILES, PreferenceHelper.FILE_TYPES, PreferenceHelper.FILE_PROFILES,
        PreferenceHelper.COMBINED_SELECTION, PreferenceHelper.PARTIAL_IMPORT_FILES,
    )

    /** A kept state; [takenMs] names it. */
    data class State(val takenMs: Long)

    private val home get() = Path(AppDirs.filesDir, HOME)
    private val save get() = Path(AppDirs.filesDir, "save")

    /** The kept states, the newest first. */
    fun states(): List<State> = folders().map { State(it.name.toLong()) }

    private fun folders(): List<Path> =
        home.listFiles().orEmpty().filter { it.name.toLongOrNull() != null && Path(it, ABOUT).exists() }.sortedByDescending { it.name.toLong() }

    /** Before the save is read: copies it aside when one is due. */
    internal fun beforeLoad(now: Long = nowMs()) = guarded("The save was not kept") {
        Path(home, STAGED).deleteRecursively()
        if (!LocalData.keeps || FullCopy.waits || files.any { !Path(save, it).exists() }) return@guarded
        val state = Path(save, "state").readBytes()
        // A start reads the save without writing it: the same files again would push out other states.
        if ((isDue(now) || versionOf(state) < FullCopyFile.SAVE_VERSION) && folders().none(::holdsTheSave)) stage()
    }

    /** After that load: [loaded] false = the save was damaged and no state to go back to. */
    internal fun afterLoad(loaded: Boolean, modes: Int, now: Long = nowMs()) = guarded("The kept save was not finished") {
        if (loaded) finish(modes, now) else Path(home, STAGED).deleteRecursively()
    }

    /** The present state, whatever its age: the user is about to leave it. */
    internal fun keepNow(modes: Int, now: Long = nowMs()): Boolean {
        guarded("The present state was not kept") {
            Path(home, STAGED).deleteRecursively()
            stage()
            finish(modes, now)
        }
        return State(now) in states()
    }

    /**
     * The weekly state of a process that stays open. An import or an edit is one job of the core thread and
     * ends in a save: between two jobs the files on the disk are whole. An unchanged save is not kept again.
     */
    internal fun keepIfDue(modes: Int, now: Long = nowMs()): Boolean =
        LocalData.keeps && !FullCopy.waits && isDue(now) && files.all { Path(save, it).exists() } && folders().none(::holdsTheSave) && keepNow(modes, now)

    /** [keepIfDue] for the model that is open. @throws CoreBusyException */
    fun keepWhileOpen(): Boolean = CoreService.onCoreThread {
        CoreService.isCoreInitialized && CoreService.isRunning && keepIfDue(CoreService.instance.getModes())
    }

    /** A state of a clock that ran ahead must not stop them until that day comes. */
    private fun isDue(now: Long): Boolean = states().firstOrNull { it.takenMs <= now }.let { it == null || now - it.takenMs >= EVERY_MS }

    private fun holdsTheSave(folder: Path): Boolean =
        files.all { name -> Path(folder, name).let { it.exists() && it.readBytes().contentEquals(Path(save, name).readBytes()) } }

    private fun stage() {
        val staged = Path(home, STAGED)
        staged.mkdirs()
        files.forEach { Path(staged, it).writeAtomic(Path(save, it).readBytes()) }
    }

    private fun finish(modes: Int, now: Long) {
        val staged = Path(home, STAGED)
        if (!staged.exists()) return
        val settings = buildJsonObject {
            PreferenceStore.values(modelSettings).forEach { (key, value) -> if (value is String) put(key, value) }
        }
        val folder = Path(home, now.toString())
        folder.mkdirs()
        files.forEach { Path(folder, it).writeAtomic(Path(staged, it).readBytes()) }
        // Last: a folder without it is no state.
        Path(folder, ABOUT).writeAtomic(buildJsonObject { put("modes", modes); put("settings", settings) }.toString().encodeToByteArray())
        staged.deleteRecursively()
        // The one just made first; those of a clock that ran ahead are the first to go.
        val (past, ahead) = folders().partition { it.name.toLong() <= now }
        val kept = (past + ahead).take(KEPT)
        home.listFiles().orEmpty().filter { it !in kept }.forEach { it.deleteRecursively() }
        FileLog.i(TAG, "The save was kept as an earlier state; ${kept.size} are kept.")
    }

    /** [state] as a full copy of this device: its save, and of the rest what is here now. null = it cannot be read. */
    internal fun contentOf(state: State, present: FullCopyFile.Content): FullCopyFile.Content? = try {
        val folder = Path(home, state.takenMs.toString())
        val about = Json.parseToJsonElement(Path(folder, ABOUT).readText()).jsonObject
        val settings = about.getValue("settings").jsonObject
        FullCopyFile.Content(
            modes = about.getValue("modes").jsonPrimitive.intOrNull ?: error("no modes"),
            settings = JsonObject(present.settings.filterKeys { it !in modelSettings } + settings.filterKeys { it in modelSettings && settings[it] is JsonPrimitive }),
            files = files.map { FullCopyFile.Entry("save/$it", state.takenMs, Path(folder, it).readBytes()) } +
                present.files.filterNot { it.name.startsWith("save/") },
        )
    } catch (e: Exception) {
        FileLog.e(TAG, "The earlier state could not be read: $e")
        null
    }

    /** Drops all of them, for a wipe; false = some of it is still there. */
    internal fun forget(): Boolean {
        guarded("The earlier states could not be deleted") { home.deleteRecursively() }
        return !home.exists()
    }

    /** The version byte behind the four letters every save file begins with. */
    private fun versionOf(state: ByteArray): Int = state.getOrNull(4)?.toInt() ?: 0

    /** A copy for later never stands in the way of what the user does now. */
    private fun guarded(problem: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            FileLog.w(TAG, "$problem: $e")
        }
    }
}
