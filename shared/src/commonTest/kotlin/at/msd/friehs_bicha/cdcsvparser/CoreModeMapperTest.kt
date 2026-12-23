package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreModeMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CoreModeMapperTest {

    @Test
    fun supportedTypesMapToCoreModes() {
        // Must stay in sync with enum Mode in cpp/Enums.h
        assertEquals(0, CoreModeMapper.toCoreMode(AppType.CdCsvParser))
        assertEquals(1, CoreModeMapper.toCoreMode(AppType.CroCard))
        assertEquals(4, CoreModeMapper.toCoreMode(AppType.Kraken))
        assertEquals(5, CoreModeMapper.toCoreMode(AppType.BlockPit))
        assertEquals(6, CoreModeMapper.toCoreMode(AppType.CurveCard))
        assertEquals(9, CoreModeMapper.toCoreMode(AppType.Flatex))
        assertEquals(10, CoreModeMapper.toCoreMode(AppType.Bitpanda))
    }

    @Test
    fun unsupportedTypesMapToNull() {
        // Null means "reject with an error", not "guess a mode" - the old
        // ordinal passthrough silently used the wrong parser here.
        assertNull(CoreModeMapper.toCoreMode(AppType.Default))
        // A mapped CSV: the core reads it through its profile line.
        assertEquals(3, CoreModeMapper.toCoreMode(AppType.Custom))
    }

    @Test
    fun detectedModesRoundTripToTheirTypes() {
        for (type in listOf(AppType.CdCsvParser, AppType.CroCard, AppType.Kraken, AppType.BlockPit, AppType.CurveCard, AppType.OwnExport, AppType.TradeRepublic, AppType.Flatex, AppType.Bitpanda, AppType.Custom)) {
            assertEquals(type, CoreModeMapper.fromCoreMode(CoreModeMapper.toCoreMode(type)!!))
        }
    }

    @Test
    fun undecidedAndNonImportModesFallBackToTheSettings() {
        // -1 = the core's "undecided"; 2 = Default is no parse mode.
        for (mode in listOf(-1, 2, 11)) assertNull(CoreModeMapper.fromCoreMode(mode))
    }
}

class AppTypeTest {

    @Test
    fun safeFromOrdinalInBounds() {
        assertEquals(AppType.CdCsvParser, AppType.safeFromOrdinal(0))
        assertEquals(AppType.Kraken, AppType.safeFromOrdinal(5))
        assertEquals(AppType.BlockPit, AppType.safeFromOrdinal(6))
    }

    @Test
    fun safeFromOrdinalOutOfBoundsFallsBack() {
        assertEquals(AppType.CdCsvParser, AppType.safeFromOrdinal(-1))
        assertEquals(AppType.CdCsvParser, AppType.safeFromOrdinal(99))
    }

    @Test
    fun safeFromName() {
        assertEquals(AppType.CroCard, AppType.safeFromName("CroCard"))
        assertNull(AppType.safeFromName("NotAType"))
        assertNull(AppType.safeFromName(""))
    }
}
