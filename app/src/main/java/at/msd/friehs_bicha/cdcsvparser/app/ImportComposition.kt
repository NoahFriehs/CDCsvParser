package at.msd.friehs_bicha.cdcsvparser.app

/**
 * Which files make up the model after an import (pure, JVM-tested). A model
 * has a crypto part (Crypto.com crypto, Kraken, BlockPit) and a card part
 * (Crypto.com card, Curve): a new file replaces the files of ITS part and
 * keeps the other part's, so a card export added next to a crypto export
 * shows both instead of replacing the portfolio. The app's own export is a
 * whole model: importing it replaces everything, and it stays the base
 * (first file) of whatever is added after it. Broker statements (Trade
 * Republic), flatex trade notes and mapped files accumulate: every one is kept, the core skips
 * rows an earlier file already booked.
 */
object ImportComposition {

    enum class Part { CRYPTO, CARD, FULL, BROKER }

    fun partOf(type: AppType): Part? = when (type) {
        AppType.CdCsvParser, AppType.Kraken, AppType.BlockPit -> Part.CRYPTO
        AppType.CroCard, AppType.CurveCard -> Part.CARD
        AppType.OwnExport -> Part.FULL
        AppType.TradeRepublic, AppType.Flatex, AppType.Custom -> Part.BROKER
        AppType.Default -> null
    }

    /**
     * The file list for importing [newFile] into a model made of [model].
     * [partOfFile] = a file's part, null = unknown (such a file is not
     * kept). The new file comes last.
     */
    fun compose(model: List<String>, newFile: String, partOfFile: (String) -> Part?): List<String> {
        val part = partOfFile(newFile) ?: return listOf(newFile)
        if (part == Part.FULL) return listOf(newFile)
        val kept = model.distinct().filter {
            it != newFile && partOfFile(it)?.let { p -> p != part || p == Part.BROKER } == true
        }
        return kept.sortedBy { partOfFile(it) != Part.FULL } + newFile
    }
}
