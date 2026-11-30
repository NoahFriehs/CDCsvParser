package at.msd.friehs_bicha.cdcsvparser.app

/**
 * Which files make up the model after an import (pure, JVM-tested). A model
 * has a crypto part (Crypto.com crypto, Kraken, BlockPit) and a card part
 * (Crypto.com card, Curve): a new file replaces the files of ITS part and
 * keeps the other part's, so a card export added next to a crypto export
 * shows both instead of replacing the portfolio.
 */
object ImportComposition {

    enum class Part { CRYPTO, CARD }

    fun partOf(type: AppType): Part? = when (type) {
        AppType.CdCsvParser, AppType.Kraken, AppType.BlockPit -> Part.CRYPTO
        AppType.CroCard, AppType.CurveCard -> Part.CARD
        AppType.Default, AppType.Custom -> null
    }

    /**
     * The file list for importing [newFile] into a model made of [model].
     * [partOfFile] = a file's part, null = unknown (such a file is not
     * kept). The new file comes last.
     */
    fun compose(model: List<String>, newFile: String, partOfFile: (String) -> Part?): List<String> {
        val part = partOfFile(newFile) ?: return listOf(newFile)
        val kept = model.distinct().filter { it != newFile && partOfFile(it)?.let { p -> p != part } == true }
        return kept + newFile
    }
}
