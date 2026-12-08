package at.msd.friehs_bicha.cdcsvparser.ui.display

import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppType

/** The provider an export comes from, as the history shows it; null = not known. */
@StringRes
fun providerLabel(type: AppType?): Int? = when (type) {
    AppType.CdCsvParser -> R.string.import_type_cdc
    AppType.CroCard -> R.string.import_type_cdc_card
    AppType.CurveCard -> R.string.import_type_curve
    AppType.Kraken -> R.string.import_type_kraken
    AppType.BlockPit -> R.string.import_type_blockpit
    AppType.TradeRepublic -> R.string.provider_trade_republic
    AppType.Flatex -> R.string.provider_flatex
    AppType.OwnExport -> R.string.provider_own_export
    AppType.Custom -> R.string.provider_mapped
    AppType.Default, null -> null
}
