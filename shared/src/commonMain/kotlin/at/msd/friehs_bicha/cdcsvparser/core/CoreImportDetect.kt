package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.isCoreInitialized
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import kotlinx.io.files.Path
import kotlinx.io.IOException
import at.msd.friehs_bicha.cdcsvparser.util.useLines
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs

/**
 * Lines a PDF's text may need before it names its bank: a flatex trade
 * confirmation's text starts with the page footer and the letterhead.
 */
private const val PDF_HEAD_LINES = 200

/**
 * The type of a history file: what its content says (the core reads the
 * header), else what the user picked for it at upload; null = neither.
 */
internal fun CoreService.typeOfFile(fileName: String): AppType? {
    val head = try {
        Path(AppDirs.filesDir, fileName).useLines { lines -> lines.take(PDF_HEAD_LINES).toList() }
    } catch (e: IOException) {
        return null
    }
    return detectedType(head) ?: ImportPrefs.fileType(fileName)
        ?: if (isCoreInitialized) MappedImport.typeOf(fileName, head.take(MappedImport.HEAD_LINES)) else null
}

/** The type the content decides (header + first data row); null = undecided. */
internal fun CoreService.detectedType(data: List<String>): AppType? {
    if (!isCoreInitialized) return null
    val head = listOfNotNull(
        data.firstOrNull(),
        data.asSequence().drop(1).firstOrNull { it.isNotBlank() },
    )
    CoreModeMapper.fromCoreMode(detectMode(head.toTypedArray()))?.let { return it }
    // Only the flatex note and Bitpanda's export (its header sits below some
    // account lines) are read from deeper lines: every other format keeps
    // its header-only detection.
    return CoreModeMapper.fromCoreMode(detectMode(data.take(PDF_HEAD_LINES).toTypedArray()))
        .takeIf { it == AppType.Flatex || it == AppType.Bitpanda }
}

/**
 * Resolves the AppType a file's content asks for: the core reads the header
 * (and, for the header Crypto.com shares between its crypto and card
 * exports, the first data row), independent of the possibly stale type
 * selected in the settings. Undecided content: the settings decide.
 */
internal fun CoreService.detectAppType(
    data: List<String>,
    appTypeFromSettings: AppType,
    fileName: String? = null,
): AppType {
    if (!isCoreInitialized) return appTypeFromSettings
    return detectedType(data)
        ?: MappedImport.typeOf(fileName, data.take(MappedImport.HEAD_LINES))
        ?: appTypeFromSettings
}

/**
 * The lines the core gets for [appType]: a mapped file leads with its profile
 * line; without [withSheet] an own export gives its rows only.
 */
internal fun coreInput(appType: AppType, fileName: String?, data: List<String>, withSheet: Boolean = true): Array<String> = when {
    appType == AppType.Custom -> MappedImport.input(fileName, data)
    appType == AppType.OwnExport && !withSheet -> OwnExportSheet.rowsOnly(data).toTypedArray()
    else -> data.toTypedArray()
}
