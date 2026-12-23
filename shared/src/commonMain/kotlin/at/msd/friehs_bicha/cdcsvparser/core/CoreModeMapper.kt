package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType

/**
 * Maps an app-facing [AppType] to the mode integer expected by the C++ core
 * (`enum Mode` in cpp/Enums.h: 0 = CDC, 1 = Card, 2 = Default, 3 = Custom,
 * 4 = Kraken, 5 = BlockPit, 6 = CurveCard, 7 = OwnExport, 8 = TradeRepublic, 9 = Flatex,
 * 10 = Bitpanda).
 *
 * Returns null for types the C++ core cannot parse. Callers must surface a
 * user-facing error instead of passing an invalid mode to the native code.
 */
object CoreModeMapper {

    fun toCoreMode(appType: AppType): Int? = when (appType) {
        AppType.CdCsvParser -> 0 // CDC
        AppType.CroCard -> 1     // Card
        AppType.Kraken -> 4      // Kraken
        AppType.BlockPit -> 5    // BlockPit
        AppType.CurveCard -> 6   // CurveCard
        AppType.OwnExport -> 7   // OwnExport (the app's own CSV export)
        AppType.TradeRepublic -> 8 // TradeRepublic (statement PDF text)
        AppType.Flatex -> 9      // Flatex (a trade confirmation's PDF text)
        AppType.Bitpanda -> 10   // Bitpanda's own CSV export
        AppType.Custom -> 3      // Custom (a CSV read through a mapping profile)

        // Not implemented in the C++ core - never pass it through.
        AppType.Default -> null
    }

    /** The inverse for a detected core mode; null = undecided or not an import type. */
    fun fromCoreMode(mode: Int): AppType? = when (mode) {
        0 -> AppType.CdCsvParser
        1 -> AppType.CroCard
        3 -> AppType.Custom
        4 -> AppType.Kraken
        5 -> AppType.BlockPit
        6 -> AppType.CurveCard
        7 -> AppType.OwnExport
        8 -> AppType.TradeRepublic
        9 -> AppType.Flatex
        10 -> AppType.Bitpanda
        else -> null
    }
}
