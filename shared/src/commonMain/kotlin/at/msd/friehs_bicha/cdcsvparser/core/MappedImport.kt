package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap

/**
 * The profile a mapped file reads through: the one the mapping screen just
 * built for it (pending until its import stored it in the core's sheet), a
 * saved user profile whose header matches, else none - the core then tries
 * its built-in profiles itself.
 */
object MappedImport {

    /** Lines read to match a profile (a bank's title block sits above the header). */
    const val HEAD_LINES = 25

    private val pending = ConcurrentMap<String, MappingProfile>()

    /** The mapping screen's profile for [fileName], used by its next import. */
    fun stage(fileName: String, profile: MappingProfile) {
        pending[fileName] = profile
    }

    /** The saved user profile [head] matches, or null (core thread). */
    fun matchingUserProfile(head: List<String>): MappingProfile? =
        CoreService.userProfiles().firstOrNull { CoreService.mappingPreview(head, it)?.matches == true }

    /** The type the profiles decide for [head]: [AppType.Custom] on a match, else null (core thread). */
    fun typeOf(fileName: String?, head: List<String>): AppType? =
        if ((fileName != null && pending.containsKey(fileName)) || matchingUserProfile(head) != null) AppType.Custom else null

    /** The core input for a mapped file: its profile line first when there is one (core thread). */
    fun input(fileName: String?, data: List<String>): Array<String> {
        val profile = fileName?.let { pending[it] } ?: matchingUserProfile(data.take(HEAD_LINES))
        return if (profile == null) data.toTypedArray() else arrayOf(profile.toLine()) + data.toTypedArray()
    }

    /**
     * After a successful import: the screen's new profile joins the saved
     * ones. Core thread, straight after the parse (the import's own save
     * persists it).
     */
    fun committed(fileName: String?) {
        val profile = fileName?.let { pending.remove(it) } ?: return
        if (!CoreService.sheetUpsertBuilt(profile.toLine())) {
            FileLog.w("MappedImport", "The core rejected the profile of $fileName; it is not saved.")
        }
    }
}
