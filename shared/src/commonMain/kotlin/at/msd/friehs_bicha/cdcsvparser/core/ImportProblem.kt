package at.msd.friehs_bicha.cdcsvparser.core

/** An import problem the user can do something about. */
sealed interface ImportProblem {
    /** Two exports of the app itself in one selection: each is a whole model. */
    data object TwoOwnExports : ImportProblem

    /** A file of the model can no longer be read (its mapping is gone); the import was refused, nothing changed. */
    data class UnreadableModelFile(val fileName: String) : ImportProblem

    /** The import landed without this file: it added no rows. */
    data class FileLeftOut(val fileName: String) : ImportProblem

    /** A start could not read this file of the model again; the saved model stays. */
    data class NotReadAgain(val fileName: String) : ImportProblem

    /** The files from before an opening that failed cannot be put back yet; until then nothing is read or stored. */
    data object CopyUnfinished : ImportProblem
}
