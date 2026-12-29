package at.msd.friehs_bicha.cdcsvparser.app

/**
 * Which files make up the model after an import (pure, JVM-tested). Exports
 * accumulate: every one is kept, because each can hold rows no other has. The
 * core skips the rows an earlier file already booked (an overlapping export of
 * the same source, an exchange's rows BlockPit already holds, a payment Curve
 * charged to the Crypto.com card). The app's own export is a whole model:
 * importing it replaces everything, and it stays the base (first file) of
 * whatever is added after it.
 */
object ImportComposition {

    enum class Part { ROWS, FULL }

    fun partOf(type: AppType): Part? = when (type) {
        AppType.CdCsvParser, AppType.Kraken, AppType.BlockPit, AppType.Bitpanda, AppType.CroCard, AppType.CurveCard,
        AppType.TradeRepublic, AppType.Flatex, AppType.Custom -> Part.ROWS
        AppType.OwnExport -> Part.FULL
        AppType.Default -> null
    }

    /**
     * The file list for importing [newFile] into a model made of [model].
     * [partOfFile] = a file's part, null = unknown (such a file is not
     * kept). The new file comes last.
     */
    fun compose(
        model: List<String>,
        newFile: String,
        partOfFile: (String) -> Part?,
    ): List<String> {
        val part = partOfFile(newFile) ?: return listOf(newFile)
        if (part == Part.FULL) return listOf(newFile)
        val kept = model.distinct().filter { it != newFile && partOfFile(it) != null }
        return kept.sortedBy { partOfFile(it) != Part.FULL } + newFile
    }

    /**
     * The first of the [model]'s files an import must not go on without:
     * neither its content nor a pick nor a mapping says how to read it, so
     * its rows would silently leave the model. Null = all are readable.
     */
    fun unreadable(model: List<String>, importing: String?, typeOfFile: (String) -> AppType?): String? =
        model.firstOrNull { it != importing && typeOfFile(it) == null }

    /** The files of the model after an import: the ones read, and those of [before] that failed this time. */
    fun modelAfter(before: List<String>, files: List<String>, read: Set<String>): List<String> =
        files.filter { it in read || it in before }

    /**
     * The order a combined selection is parsed in: the app's own export is a
     * whole model the core only takes as the first file, so it moves to the
     * front; the rest keeps its order. Null = two own exports, which cannot
     * share one model.
     */
    fun parseOrder(files: List<String>, typeOfFile: (String) -> AppType?): List<String>? {
        val (wholeModels, others) = files.partition { typeOfFile(it) == AppType.OwnExport }
        return if (wholeModels.size > 1) null else wholeModels + others
    }
}
