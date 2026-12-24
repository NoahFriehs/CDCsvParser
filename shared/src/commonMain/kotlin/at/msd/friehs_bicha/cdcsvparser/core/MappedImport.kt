package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.useLines
import kotlinx.io.IOException
import kotlinx.io.files.Path

/**
 * The profile a mapped file reads through: the one the mapping screen just
 * built for it (pending until its import stored it in the core's sheet), a
 * saved user profile whose header matches, the one the file was imported
 * with, else none - the core then tries its built-in profiles itself.
 */
object MappedImport {

    /** Lines read to match a profile (a bank's title block sits above the header). */
    const val HEAD_LINES = 25

    private val pending = ConcurrentMap<String, MappingProfile>()

    /** file -> the profile line of its running import, until [committed]. */
    private val readWith = ConcurrentMap<String, String>()

    /** The mapping screen's profile for [fileName], used by its next import. */
    fun stage(fileName: String, profile: MappingProfile) {
        pending[fileName] = profile
    }

    /** The import with the staged profile failed: the file is unknown again. */
    fun unstage(fileName: String) {
        pending.remove(fileName)
        readWith.remove(fileName)
    }

    /** The saved user profile [head] matches, or null (core thread). */
    fun matchingUserProfile(head: List<String>): MappingProfile? =
        CoreService.userProfiles().firstOrNull { CoreService.mappingPreview(head, it)?.matches == true }

    /** The profile [fileName] reads through, see [choose] (core thread). */
    private fun profileFor(fileName: String?, head: List<String>): MappingProfile? =
        choose(
            pending = fileName?.let { pending[it] },
            saved = { matchingUserProfile(head) },
            kept = { fileName?.let { ImportPrefs.fileProfile(it) }?.let { MappingProfile.fromLine(it) } },
        )

    /**
     * The mapping screen's new profile, else the saved one that matches (it
     * may have been edited since), else the one the file was imported with.
     */
    internal fun choose(
        pending: MappingProfile?,
        saved: () -> MappingProfile?,
        kept: () -> MappingProfile?,
    ): MappingProfile? = pending ?: saved() ?: kept()

    /** The type the profiles decide for [head]: [AppType.Custom] on a match, else null (core thread). */
    fun typeOf(fileName: String?, head: List<String>): AppType? =
        if (profileFor(fileName, head) != null) AppType.Custom else null

    /** The core input for a mapped file: its profile line first when there is one (core thread). */
    fun input(fileName: String?, data: List<String>): Array<String> {
        val line = profileFor(fileName, data.take(HEAD_LINES))?.toLine() ?: return data.toTypedArray()
        if (fileName != null) readWith[fileName] = line
        return arrayOf(line) + data.toTypedArray()
    }

    /**
     * After a successful import: the file keeps the profile it was read
     * with, and the screen's new profile joins the saved ones. Core thread,
     * straight after the parse (the import's own save persists it).
     */
    fun committed(fileName: String?) {
        if (fileName == null) return
        readWith.remove(fileName)?.let { ImportPrefs.setFileProfile(fileName, it) }
        val profile = pending.remove(fileName) ?: return
        if (!CoreService.sheetUpsertBuilt(profile.toLine())) {
            FileLog.w("MappedImport", "The core rejected the profile of $fileName; it is not saved.")
        }
    }

    /**
     * Before the saved profile [id] is deleted: the model files it reads and
     * that kept none yet (imported before files kept theirs) keep it (core
     * thread).
     */
    fun keepForModelFiles(id: String) {
        for (name in ImportPrefs.modelFiles) {
            if (ImportPrefs.fileProfile(name) != null) continue
            val head = try {
                Path(AppDirs.filesDir, name).useLines { lines -> lines.take(HEAD_LINES).toList() }
            } catch (e: IOException) {
                continue
            }
            matchingUserProfile(head)?.takeIf { it.id == id }?.let { ImportPrefs.setFileProfile(name, it.toLine()) }
        }
    }
}
