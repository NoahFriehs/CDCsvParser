package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.general.ImportNotes
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.COMBINED_SELECTION
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.FILE_PROFILES
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.FILE_TYPES
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.MODEL_FILES
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.OPEN_PICK
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.PARTIAL_IMPORT_FILES

/** What the live model was built from: its history files, their types, the combined view, the cut imports. */
object ImportPrefs {
    /** The picked file whose type is still being asked (see StoredOpenPick); null = no open question. */
    var openPick: String?
        get() {
            PreferenceStore.awaitLoaded()
            return PreferenceStore.cachedString(OPEN_PICK)?.takeIf { it.isNotEmpty() }
        }
        set(value) = PreferenceStore.write(OPEN_PICK, value.orEmpty())

    /**
     * The history files the live model was built from (one for a plain
     * import, several for a combined one; empty = not from history files,
     * e.g. a cloud restore). The next import keeps the files of the other
     * part (see ImportComposition) and the fast-start rebuild re-parses them.
     */
    var modelFiles: List<String>
        get() = PreferenceStore.str(MODEL_FILES).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        set(value) = PreferenceStore.write(MODEL_FILES, value.distinct().joinToString(","))

    /**
     * False only for an install that never recorded its model files (built
     * before the record existed); an empty record means the model came from
     * no history file (a cloud restore) or its files were deleted.
     */
    val hasModelFilesRecord: Boolean
        get() = PreferenceStore.str(MODEL_FILES) != null

    /** The type the user picked for a file whose content did not decide it; null = none picked. */
    fun fileType(fileName: String): AppType? {
        PreferenceStore.awaitLoaded()
        return fileTypes()[fileName]
    }

    fun setFileType(fileName: String, type: AppType) {
        PreferenceStore.awaitLoaded()
        val value = (fileTypes() + (fileName to type)).entries.joinToString(",") { "${it.key}=${it.value.name}" }
        PreferenceStore.write(FILE_TYPES, value)
    }

    fun forgetFileType(fileName: String) {
        PreferenceStore.awaitLoaded()
        PreferenceStore.write(FILE_TYPES, (fileTypes() - fileName).entries.joinToString(",") { "${it.key}=${it.value.name}" })
    }

    private fun fileTypes(): Map<String, AppType> =
        PreferenceStore.cachedString(FILE_TYPES).orEmpty().split(',').mapNotNull { entry ->
            val name = entry.substringBefore('=', "")
            val type = AppType.safeFromName(entry.substringAfter('=', ""))
            if (name.isEmpty() || type == null) null else name to type
        }.toMap()

    /**
     * The profile line a mapped file was imported with: its rows are read
     * from the file again on every rebuild, also after the user deleted the
     * profile. Null = none kept.
     */
    fun fileProfile(fileName: String): String? {
        PreferenceStore.awaitLoaded()
        return fileProfiles()[fileName]
    }

    fun setFileProfile(fileName: String, profileLine: String) {
        PreferenceStore.awaitLoaded()
        writeFileProfiles(fileProfiles() + (fileName to profileLine))
    }

    fun forgetFileProfiles(fileNames: Collection<String>) {
        PreferenceStore.awaitLoaded()
        val kept = fileProfiles()
        if (fileNames.any { it in kept }) writeFileProfiles(kept - fileNames.toSet())
    }

    private fun writeFileProfiles(profiles: Map<String, String>) =
        PreferenceStore.write(FILE_PROFILES, profiles.entries.joinToString("\n") { "${it.key}\t${it.value}" })

    private fun fileProfiles(): Map<String, String> =
        PreferenceStore.cachedString(FILE_PROFILES).orEmpty().lines()
            .filter { '\t' in it }
            .associate { it.substringBefore('\t') to it.substringAfter('\t') }

    /**
     * The history file names of the persisted combined view (empty = the
     * live model is a plain single file, not a union). Normalized on every
     * read and write, so a stale or corrupted value degrades to a smaller
     * selection, never a pipeline error. Set on a successful combined
     * import, cleared by every plain re-import / restore that REPLACES the
     * model.
     */
    var combinedSelection: List<String>
        get() = HistoryFileUtil.normalizeCombinedSelection(PreferenceStore.str(COMBINED_SELECTION).orEmpty().split(','))
        set(value) = PreferenceStore.write(COMBINED_SELECTION, HistoryFileUtil.normalizeCombinedSelection(value).joinToString(","))

    /**
     * The history file names whose import parse was cut by the parse
     * budget (empty = every import landed whole). The caller intersects
     * with the files actually on disk (a removed file's entry is stale).
     */
    val partialImportedFiles: Set<String>
        get() = ImportNotes.loadPartialImported(PreferenceStore.str(PARTIAL_IMPORT_FILES))

    /**
     * Marks [fileNames] as partially imported. Written by the import
     * pipeline on the cpp-core thread right after the cut state is read
     * (one cache read + one async persist - never a block on that thread).
     */
    fun recordPartialImport(fileNames: Collection<String>) {
        if (fileNames.isEmpty()) return
        val old = PreferenceStore.str(PARTIAL_IMPORT_FILES)
        val value = ImportNotes.mergePartialImported(old, fileNames)
        if (value != old) PreferenceStore.write(PARTIAL_IMPORT_FILES, value)
    }

    /**
     * Removes [fileNames] from the partially-imported marker: a file of the
     * same name re-imported WITHOUT a cut is now whole in the model, so its
     * chip goes with the re-import. Same threading as [recordPartialImport].
     */
    fun clearPartialImport(fileNames: Collection<String>) {
        if (fileNames.isEmpty()) return
        val old = PreferenceStore.str(PARTIAL_IMPORT_FILES)
        val value = ImportNotes.removePartialImported(old, fileNames)
        if (value != old) PreferenceStore.write(PARTIAL_IMPORT_FILES, value)
    }
}
