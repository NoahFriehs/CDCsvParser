package at.msd.friehs_bicha.cdcsvparser.ui.display

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import java.time.YearMonth

/**
 * One in-app guide per export the importer reads: where the provider keeps
 * it, what the app takes from it. [checked] is the month the steps were last
 * compared with the provider's own help; [verified] = false marks steps no
 * official source confirmed yet (the sheet says so instead of the date).
 */
enum class ExportSource(
    @StringRes val title: Int,
    @StringRes val fileKind: Int,
    @ArrayRes val steps: Int,
    @StringRes val reads: Int,
    @StringRes val tips: Int,
    /** The provider's help page (localized resource), null when there is no public one. */
    @StringRes val helpUrl: Int?,
    val checked: YearMonth,
    val verified: Boolean = true,
) {
    CdcApp(
        R.string.import_type_cdc, R.string.guide_kind_csv, R.array.guide_cdc_app_steps,
        R.string.guide_cdc_app_reads, R.string.guide_cdc_app_tips, R.string.guide_cdc_help_url,
        YearMonth.of(2026, 12),
    ),
    CdcCard(
        R.string.import_type_cdc_card, R.string.guide_kind_csv, R.array.guide_cdc_card_steps,
        R.string.guide_cdc_card_reads, R.string.guide_cdc_card_tips, R.string.guide_cdc_help_url,
        YearMonth.of(2026, 12),
    ),
    TrCsv(
        R.string.guide_tr_csv_title, R.string.guide_kind_csv, R.array.guide_tr_csv_steps,
        R.string.guide_tr_csv_reads, R.string.guide_tr_csv_tips, null,
        YearMonth.of(2026, 12),
    ),
    TrPdf(
        R.string.guide_tr_pdf_title, R.string.guide_kind_pdf, R.array.guide_tr_pdf_steps,
        R.string.guide_tr_pdf_reads, R.string.guide_tr_pdf_tips, null,
        YearMonth.of(2026, 12),
    ),
    Kraken(
        R.string.import_type_kraken, R.string.guide_kind_csv, R.array.guide_kraken_steps,
        R.string.guide_kraken_reads, R.string.guide_kraken_tips, R.string.guide_kraken_help_url,
        YearMonth.of(2026, 12),
    ),
    BlockPit(
        R.string.import_type_blockpit, R.string.guide_kind_csv, R.array.guide_blockpit_steps,
        R.string.guide_blockpit_reads, R.string.guide_blockpit_tips, R.string.guide_blockpit_help_url,
        YearMonth.of(2026, 12),
    ),
    Curve(
        R.string.import_type_curve, R.string.guide_kind_csv, R.array.guide_curve_steps,
        R.string.guide_curve_reads, R.string.guide_curve_tips, null,
        YearMonth.of(2026, 12), verified = false,
    ),
    OwnExport(
        R.string.provider_own_export, R.string.guide_kind_csv, R.array.guide_own_export_steps,
        R.string.guide_own_export_reads, R.string.guide_own_export_tips, null,
        YearMonth.of(2026, 12),
    ),
    Flatex(
        R.string.guide_flatex_title, R.string.guide_kind_csv, R.array.guide_flatex_steps,
        R.string.guide_flatex_reads, R.string.guide_flatex_tips, null,
        YearMonth.of(2026, 12), verified = false,
    ),
    FlatexPdf(
        R.string.guide_flatex_pdf_title, R.string.guide_kind_pdf, R.array.guide_flatex_pdf_steps,
        R.string.guide_flatex_pdf_reads, R.string.guide_flatex_pdf_tips, null,
        YearMonth.of(2026, 12), verified = false,
    ),
    OtherCsv(
        R.string.guide_other_title, R.string.guide_kind_csv, R.array.guide_other_steps,
        R.string.guide_other_reads, R.string.guide_other_tips, null,
        YearMonth.of(2026, 12),
    ),
}

object ExportGuides {
    /**
     * Guides kept but not shown: flatex.at offers no transaction CSV (its
     * trade confirmation PDFs are read instead), so the provisional flatex
     * CSV profile is disabled in the core and its guide hidden.
     */
    val disabled: Set<ExportSource> = setOf(ExportSource.Flatex)

    /** The guides the app lists. */
    val shown: List<ExportSource> get() = ExportSource.entries.filterNot { it in disabled }

    /** The guides of the exports an import type reads; empty for the types no export produces. */
    fun forType(type: AppType): List<ExportSource> = when (type) {
        AppType.CdCsvParser -> listOf(ExportSource.CdcApp)
        AppType.CroCard -> listOf(ExportSource.CdcCard)
        AppType.CurveCard -> listOf(ExportSource.Curve)
        AppType.Kraken -> listOf(ExportSource.Kraken)
        AppType.BlockPit -> listOf(ExportSource.BlockPit)
        // The CSV first: it carries the per-trade fees and taxes the PDF lacks.
        AppType.TradeRepublic -> listOf(ExportSource.TrCsv, ExportSource.TrPdf)
        AppType.OwnExport -> listOf(ExportSource.OwnExport)
        AppType.Flatex -> listOf(ExportSource.FlatexPdf)
        // A mapped file: the generic mapping, and the built-in profiles it covers.
        AppType.Custom -> listOf(ExportSource.OtherCsv)
        AppType.Default -> emptyList()
    }
}
