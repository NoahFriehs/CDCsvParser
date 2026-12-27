package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format.char

/**
 * The suggested file name of the SAF data export: the app prefix + the
 * pick time (so repeated exports of the same state stay separate
 * archives) + the .csv extension. Machine-English and locale-neutral
 * (the artifact is an archive, not a display string).
 */
object ExportFileNaming {

    private val PICK_TIME = LocalDateTime.Format {
        date(LocalDate.Formats.ISO)
        char('-')
        hour(); char('-'); minute(); char('-'); second()
    }

    /** The suggested name for an export picked at [now]. */
    fun suggestedName(now: LocalDateTime): String =
        "cdcsvparser-export-" + PICK_TIME.format(now) + ".csv"

    /** The suggested name for a full copy saved at [now]. */
    fun copyName(now: LocalDateTime): String =
        "cdcsvparser-copy-" + PICK_TIME.format(now) + FullCopyFile.EXTENSION
}
