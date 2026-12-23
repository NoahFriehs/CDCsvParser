package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_bitpanda
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_blockpit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_curve
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.provider_flatex
import at.msd.friehs_bicha.cdcsvparser.shared.resources.provider_mapped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.provider_own_export
import at.msd.friehs_bicha.cdcsvparser.shared.resources.provider_trade_republic
import org.jetbrains.compose.resources.StringResource

/** The provider an export comes from, as the history shows it; null = not known. */
fun providerLabel(type: AppType?): StringResource? = when (type) {
    AppType.CdCsvParser -> Res.string.import_type_cdc
    AppType.CroCard -> Res.string.import_type_cdc_card
    AppType.CurveCard -> Res.string.import_type_curve
    AppType.Kraken -> Res.string.import_type_kraken
    AppType.BlockPit -> Res.string.import_type_blockpit
    AppType.Bitpanda -> Res.string.import_type_bitpanda
    AppType.TradeRepublic -> Res.string.provider_trade_republic
    AppType.Flatex -> Res.string.provider_flatex
    AppType.OwnExport -> Res.string.provider_own_export
    AppType.Custom -> Res.string.provider_mapped
    AppType.Default, null -> null
}
