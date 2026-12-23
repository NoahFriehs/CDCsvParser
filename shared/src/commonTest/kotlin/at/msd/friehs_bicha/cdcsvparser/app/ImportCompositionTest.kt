package at.msd.friehs_bicha.cdcsvparser.app

import kotlin.test.Test
import kotlin.test.assertEquals

class ImportCompositionTest {

    private val types = mapOf(
        "blockpit.csv" to AppType.BlockPit,
        "kraken.csv" to AppType.Kraken,
        "bitpanda.csv" to AppType.Bitpanda,
        "curve.csv" to AppType.CurveCard,
        "card.csv" to AppType.CroCard,
        "cdc.csv" to AppType.CdCsvParser,
        "cdc2.csv" to AppType.CdCsvParser,
        "curve2.csv" to AppType.CurveCard,
        "backup.csv" to AppType.OwnExport,
        "tr1.csv" to AppType.TradeRepublic,
        "tr2.csv" to AppType.TradeRepublic,
        "mapped.csv" to AppType.Custom,
        "flatex1.csv" to AppType.Flatex,
        "flatex2.csv" to AppType.Flatex,
    )
    private fun compose(model: List<String>, file: String) =
        ImportComposition.compose(model, file, { a, b -> types[a] != null && types[a] == types[b] }) {
            types[it]?.let { t -> ImportComposition.partOf(t) }
        }

    @Test
    fun aCardFileJoinsTheCryptoPart() {
        assertEquals(listOf("blockpit.csv", "curve.csv"), compose(listOf("blockpit.csv"), "curve.csv"))
        assertEquals(listOf("curve.csv", "blockpit.csv"), compose(listOf("curve.csv"), "blockpit.csv"))
    }

    @Test
    fun cryptoExportsAccumulate() {
        // Kraken next to Crypto.com, a second Crypto.com span, BlockPit next to both:
        // the core drops what two files share.
        assertEquals(listOf("cdc.csv", "kraken.csv"), compose(listOf("cdc.csv"), "kraken.csv"))
        assertEquals(listOf("cdc.csv", "cdc2.csv"), compose(listOf("cdc.csv"), "cdc2.csv"))
        assertEquals(listOf("blockpit.csv", "bitpanda.csv"), compose(listOf("blockpit.csv"), "bitpanda.csv"))
        assertEquals(
            listOf("blockpit.csv", "kraken.csv", "curve.csv", "cdc.csv"),
            compose(listOf("blockpit.csv", "kraken.csv", "curve.csv"), "cdc.csv"),
        )
    }

    @Test
    fun aCardExportReplacesTheOtherCardType() {
        assertEquals(listOf("blockpit.csv", "card.csv"), compose(listOf("blockpit.csv", "curve.csv"), "card.csv"))
        // Two spans of the same card export stay together.
        assertEquals(listOf("curve.csv", "curve2.csv"), compose(listOf("curve.csv"), "curve2.csv"))
    }

    @Test
    fun reopeningAModelFileOrAnUnknownFile() {
        assertEquals(listOf("curve.csv", "blockpit.csv"), compose(listOf("blockpit.csv", "curve.csv"), "blockpit.csv"))
        assertEquals(listOf("mystery.csv"), compose(listOf("blockpit.csv"), "mystery.csv"))
        assertEquals(listOf("blockpit.csv"), compose(listOf("mystery.csv"), "blockpit.csv"))
    }

    @Test
    fun theOwnExportIsAWholeModelAndStaysTheBase() {
        assertEquals(listOf("backup.csv"), compose(listOf("blockpit.csv", "curve.csv"), "backup.csv"))
        assertEquals(listOf("backup.csv", "curve.csv"), compose(listOf("backup.csv"), "curve.csv"))
        assertEquals(listOf("backup.csv", "curve.csv", "blockpit.csv", "cdc.csv"), compose(listOf("curve.csv", "backup.csv", "blockpit.csv"), "cdc.csv"))
    }

    @Test
    fun brokerStatementsAccumulate() {
        assertEquals(listOf("tr1.csv", "tr2.csv"), compose(listOf("tr1.csv"), "tr2.csv"))
        assertEquals(listOf("tr1.csv", "blockpit.csv", "curve.csv", "cdc.csv"), compose(listOf("tr1.csv", "blockpit.csv", "curve.csv"), "cdc.csv"))
        assertEquals(listOf("backup.csv", "tr1.csv"), compose(listOf("backup.csv"), "tr1.csv"))
    }

    @Test
    fun mappedFilesAccumulateLikeBrokerStatements() {
        assertEquals(listOf("tr1.csv", "mapped.csv"), compose(listOf("tr1.csv"), "mapped.csv"))
        assertEquals(listOf("cdc.csv", "mapped.csv", "tr1.csv"), compose(listOf("cdc.csv", "mapped.csv"), "tr1.csv"))
    }

    @Test
    fun flatexNotesAccumulateNextToEverything() {
        // One note per order: every note stays, and so do the other files.
        assertEquals(listOf("flatex1.csv", "flatex2.csv"), compose(listOf("flatex1.csv"), "flatex2.csv"))
        assertEquals(
            listOf("cdc.csv", "tr1.csv", "flatex1.csv", "flatex2.csv"),
            compose(listOf("cdc.csv", "tr1.csv", "flatex1.csv"), "flatex2.csv"),
        )
    }
}
