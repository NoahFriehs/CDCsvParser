package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bank_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bank_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bank_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bank_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bitpanda_help_url
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bitpanda_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bitpanda_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_bitpanda_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_blockpit_help_url
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_blockpit_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_blockpit_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_blockpit_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_app_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_app_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_app_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_card_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_card_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_card_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_cdc_help_url
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_curve_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_curve_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_curve_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_pdf_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_pdf_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_pdf_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_pdf_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_flatex_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kind_csv
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kind_pdf
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kraken_help_url
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kraken_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kraken_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_kraken_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_other_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_other_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_other_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_other_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_own_export_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_own_export_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_own_export_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_csv_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_csv_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_csv_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_csv_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_pdf_reads
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_pdf_steps
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_pdf_tips
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guide_tr_pdf_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_bitpanda
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_blockpit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_curve
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.provider_own_export
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.StringResource

/**
 * One in-app guide per export the importer reads: where the provider keeps
 * it, what the app takes from it. [checked] is the month the steps were last
 * compared with the provider's own help; [verified] = false marks steps no
 * official source confirmed yet (the sheet says so instead of the date).
 */
enum class ExportSource(
    val title: StringResource,
    val fileKind: StringResource,
    val steps: StringArrayResource,
    val reads: StringResource,
    val tips: StringResource,
    /** The provider's help page (localized resource), null when there is no public one. */
    val helpUrl: StringResource?,
    val checked: YearMonth,
    val verified: Boolean = true,
) {
    CdcApp(
        Res.string.import_type_cdc, Res.string.guide_kind_csv, Res.array.guide_cdc_app_steps,
        Res.string.guide_cdc_app_reads, Res.string.guide_cdc_app_tips, Res.string.guide_cdc_help_url,
        YearMonth(2026, 12),
    ),
    CdcCard(
        Res.string.import_type_cdc_card, Res.string.guide_kind_csv, Res.array.guide_cdc_card_steps,
        Res.string.guide_cdc_card_reads, Res.string.guide_cdc_card_tips, Res.string.guide_cdc_help_url,
        YearMonth(2026, 12),
    ),
    TrCsv(
        Res.string.guide_tr_csv_title, Res.string.guide_kind_csv, Res.array.guide_tr_csv_steps,
        Res.string.guide_tr_csv_reads, Res.string.guide_tr_csv_tips, null,
        YearMonth(2026, 12),
    ),
    TrPdf(
        Res.string.guide_tr_pdf_title, Res.string.guide_kind_pdf, Res.array.guide_tr_pdf_steps,
        Res.string.guide_tr_pdf_reads, Res.string.guide_tr_pdf_tips, null,
        YearMonth(2026, 12),
    ),
    Kraken(
        Res.string.import_type_kraken, Res.string.guide_kind_csv, Res.array.guide_kraken_steps,
        Res.string.guide_kraken_reads, Res.string.guide_kraken_tips, Res.string.guide_kraken_help_url,
        YearMonth(2026, 12),
    ),
    BlockPit(
        Res.string.import_type_blockpit, Res.string.guide_kind_csv, Res.array.guide_blockpit_steps,
        Res.string.guide_blockpit_reads, Res.string.guide_blockpit_tips, Res.string.guide_blockpit_help_url,
        YearMonth(2026, 12),
    ),
    Bitpanda(
        Res.string.import_type_bitpanda, Res.string.guide_kind_csv, Res.array.guide_bitpanda_steps,
        Res.string.guide_bitpanda_reads, Res.string.guide_bitpanda_tips, Res.string.guide_bitpanda_help_url,
        YearMonth(2026, 12),
    ),
    Curve(
        Res.string.import_type_curve, Res.string.guide_kind_csv, Res.array.guide_curve_steps,
        Res.string.guide_curve_reads, Res.string.guide_curve_tips, null,
        YearMonth(2026, 12), verified = false,
    ),
    OwnExport(
        Res.string.provider_own_export, Res.string.guide_kind_csv, Res.array.guide_own_export_steps,
        Res.string.guide_own_export_reads, Res.string.guide_own_export_tips, null,
        YearMonth(2026, 12),
    ),
    Flatex(
        Res.string.guide_flatex_title, Res.string.guide_kind_csv, Res.array.guide_flatex_steps,
        Res.string.guide_flatex_reads, Res.string.guide_flatex_tips, null,
        YearMonth(2026, 12), verified = false,
    ),
    FlatexPdf(
        Res.string.guide_flatex_pdf_title, Res.string.guide_kind_pdf, Res.array.guide_flatex_pdf_steps,
        Res.string.guide_flatex_pdf_reads, Res.string.guide_flatex_pdf_tips, null,
        YearMonth(2026, 12), verified = false,
    ),
    BankCsv(
        Res.string.guide_bank_title, Res.string.guide_kind_csv, Res.array.guide_bank_steps,
        Res.string.guide_bank_reads, Res.string.guide_bank_tips, null,
        YearMonth(2026, 12),
    ),
    OtherCsv(
        Res.string.guide_other_title, Res.string.guide_kind_csv, Res.array.guide_other_steps,
        Res.string.guide_other_reads, Res.string.guide_other_tips, null,
        YearMonth(2026, 12),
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
        AppType.Bitpanda -> listOf(ExportSource.Bitpanda)
        // The CSV first: it carries the per-trade fees and taxes the PDF lacks.
        AppType.TradeRepublic -> listOf(ExportSource.TrCsv, ExportSource.TrPdf)
        AppType.OwnExport -> listOf(ExportSource.OwnExport)
        AppType.Flatex -> listOf(ExportSource.FlatexPdf)
        // A mapped file: the generic mapping, and the built-in profiles it covers.
        AppType.Custom -> listOf(ExportSource.OtherCsv, ExportSource.BankCsv)
        AppType.Default -> emptyList()
    }
}
