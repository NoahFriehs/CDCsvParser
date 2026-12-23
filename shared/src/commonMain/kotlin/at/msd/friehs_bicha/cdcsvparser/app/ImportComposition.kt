package at.msd.friehs_bicha.cdcsvparser.app

/**
 * Which files make up the model after an import (pure, JVM-tested). Crypto
 * exports (Crypto.com crypto, Kraken, BlockPit, Bitpanda), broker statements (Trade
 * Republic), flatex trade notes and mapped files accumulate: every one is
 * kept, the core skips rows an earlier file already booked (an overlapping
 * export of the same source, an exchange's rows BlockPit already holds).
 * The card part (Crypto.com card, Curve) keeps exports of the same type; a
 * card export of the other type replaces them (Curve charges the card, both
 * would count the spend twice). The app's own export is a whole model:
 * importing it replaces everything, and it stays the base (first file) of
 * whatever is added after it.
 */
object ImportComposition {

    enum class Part { CRYPTO, CARD, FULL, BROKER }

    fun partOf(type: AppType): Part? = when (type) {
        AppType.CdCsvParser, AppType.Kraken, AppType.BlockPit, AppType.Bitpanda -> Part.CRYPTO
        AppType.CroCard, AppType.CurveCard -> Part.CARD
        AppType.OwnExport -> Part.FULL
        AppType.TradeRepublic, AppType.Flatex, AppType.Custom -> Part.BROKER
        AppType.Default -> null
    }

    /**
     * The file list for importing [newFile] into a model made of [model].
     * [partOfFile] = a file's part, null = unknown (such a file is not
     * kept); [sameType] = two files of one export type. The new file comes
     * last.
     */
    fun compose(
        model: List<String>,
        newFile: String,
        sameType: (String, String) -> Boolean = { _, _ -> false },
        partOfFile: (String) -> Part?,
    ): List<String> {
        val part = partOfFile(newFile) ?: return listOf(newFile)
        if (part == Part.FULL) return listOf(newFile)
        val kept = model.distinct().filter {
            it != newFile && partOfFile(it)?.let { p ->
                p != part || p == Part.BROKER || p == Part.CRYPTO || sameType(it, newFile)
            } == true
        }
        return kept.sortedBy { partOfFile(it) != Part.FULL } + newFile
    }
}
