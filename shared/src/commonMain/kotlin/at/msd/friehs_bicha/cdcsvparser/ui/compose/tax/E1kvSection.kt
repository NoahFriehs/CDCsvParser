package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_copy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_e1_heading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_export_csv
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_export_pdf
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_171
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_172
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_173
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_174
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_175
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_176
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_801
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_860
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_861
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_862
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_863
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_891
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_892
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_895
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_896
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_897
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_898
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_899
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_936
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_937
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_981
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_982
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_984
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_994
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_995
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_kz_998
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_crypto_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_deemed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_foreign_wht
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_form
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_freigrenze
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_incomplete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_leftout
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_loss_offset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_netsale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_noform
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_notaxrow
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_oldreward
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_opt2022
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_own_proof
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_opt2022_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_spec
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_spec_frei
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_spec_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_uncovered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_wht_capped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_wht_gross
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_wht_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_note_withheld_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_option_2022
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_wht_enter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_wht_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_copy_24
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberClipboard
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * One year of the E1kv: the Kennzahlen with their amounts (tap = the rows
 * behind one, the icon copies the amount as FinanzOnline takes it), the
 * notes, the foreign withholding tax entry and the exports. The E1's
 * speculation line (2021 / 2022) sits in its own block; [option2022] is the
 * state of the 2022 option, null when the year has nothing it would move.
 */
@Composable
fun E1kvSection(
    year: Int,
    data: E1kvLines.Year?,
    foreignTaxEur: Double?,
    onOpen: (ref: String, label: String) -> (() -> Unit)?,
    onEditForeignTax: () -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit,
    onCopied: (String) -> Unit,
    option2022: Boolean? = null,
    onOption2022: (Boolean) -> Unit = {},
) {
    val copy = rememberClipboard()
    Card(
        shape = CardCorners,
        colors = sectionCardColors(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(Res.string.e1kv_title, year), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.e1kv_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val rows = data?.kz.orEmpty()
            val (e1Rows, kvRows) = rows.partition { it.code == E1kvLines.E1_SPECULATION }
            if (E1kvLines.nothingToEnter(data)) {
                Text(stringResource(Res.string.e1kv_none), style = MaterialTheme.typography.bodyMedium)
            }
            val blocks = listOf(null to kvRows, stringResource(Res.string.e1kv_e1_heading) to e1Rows)
            blocks.forEach { (heading, block) ->
                if (block.isNotEmpty() && heading != null) {
                    Text(heading, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                }
                block.forEach { kz ->
                    val label = stringResource(kzLabel(kz.code))
                    val copied = stringResource(Res.string.e1kv_copied, kz.code)
                    val onClick = kz.ref?.let { onOpen(it, "KZ ${kz.code} · $label") }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(Res.string.e1kv_kz, kz.code), style = MaterialTheme.typography.titleSmall)
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            StringHelper.formatAmountToString(kz.amountEur, 2, "EUR", false),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.rowValue(),
                        )
                        HintIconButton(stringResource(Res.string.e1kv_copy, kz.code), onClick = {
                            if (copy("KZ ${kz.code}", E1kvLines.formAmount(kz.amountEur))) onCopied(copied)
                        }) {
                            Icon(
                                painterResource(Res.drawable.ic_copy_24),
                                contentDescription = stringResource(Res.string.e1kv_copy, kz.code),
                            )
                        }
                    }
                }
            }
            data?.notes.orEmpty().forEach { note ->
                noteText(note)?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (note.isWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            option2022?.let { on -> TaxSwitch(stringResource(Res.string.e1kv_option_2022), on, onOption2022) }
            // An unmapped year has no Kennzahl the entry could go into.
            if (!E1kvLines.unmapped(data)) ForeignTaxRow(foreignTaxEur, onEditForeignTax)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExportPdf, enabled = rows.isNotEmpty()) {
                    Text(stringResource(Res.string.e1kv_export_pdf))
                }
                OutlinedButton(onClick = onExportCsv, enabled = rows.isNotEmpty()) {
                    Text(stringResource(Res.string.e1kv_export_csv))
                }
            }
        }
    }
}

@Composable
private fun ForeignTaxRow(eur: Double?, onEdit: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 6.dp),
    ) {
        Text(
            stringResource(Res.string.e1kv_wht_row),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            eur?.let { StringHelper.formatAmountToString(it, 2, "EUR", false) } ?: stringResource(Res.string.e1kv_wht_enter),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.rowValue(),
        )
    }
}

fun kzLabel(code: Int): StringResource = when (code) {
    862 -> Res.string.e1kv_kz_862
    863 -> Res.string.e1kv_kz_863
    981 -> Res.string.e1kv_kz_981
    994 -> Res.string.e1kv_kz_994
    891 -> Res.string.e1kv_kz_891
    892 -> Res.string.e1kv_kz_892
    982 -> Res.string.e1kv_kz_982
    995 -> Res.string.e1kv_kz_995
    895 -> Res.string.e1kv_kz_895
    896 -> Res.string.e1kv_kz_896
    984 -> Res.string.e1kv_kz_984
    897 -> Res.string.e1kv_kz_897
    898 -> Res.string.e1kv_kz_898
    936 -> Res.string.e1kv_kz_936
    937 -> Res.string.e1kv_kz_937
    171 -> Res.string.e1kv_kz_171
    172 -> Res.string.e1kv_kz_172
    173 -> Res.string.e1kv_kz_173
    174 -> Res.string.e1kv_kz_174
    175 -> Res.string.e1kv_kz_175
    176 -> Res.string.e1kv_kz_176
    860 -> Res.string.e1kv_kz_860
    861 -> Res.string.e1kv_kz_861
    899 -> Res.string.e1kv_kz_899
    E1kvLines.E1_SPECULATION -> Res.string.e1kv_kz_801
    else -> Res.string.e1kv_kz_998
}

/** A note's EUR argument ("3000.00") in the display locale; [masked] = the screen's, which follows the privacy mode (the PDF does not). */
internal fun noteAmount(arg: String?, masked: Boolean): String =
    arg?.toDoubleOrNull()?.let { StringHelper.formatAmountToString(it, 2, "", respectPrivacy = masked).trim() } ?: arg.orEmpty()

/** The note's text; null for a code this build does not explain. */
@Composable
fun noteText(note: E1kvLines.Note): String? =
    noteText(note, masked = true, { res, args -> stringResource(res, *args) }, { res, n -> pluralStringResource(res, n, n) })

/** [noteText] outside the composition (the PDF): the caller's own way to read a text. */
internal inline fun noteText(
    note: E1kvLines.Note,
    masked: Boolean,
    string: (StringResource, Array<Any>) -> String,
    plural: (PluralStringResource, Int) -> String,
): String? = when (note.code) {
    "FORM" -> string(Res.string.e1kv_note_form, arrayOf(note.arg.orEmpty()))
    "NOFORM" -> string(Res.string.e1kv_note_noform, arrayOf(note.arg.orEmpty()))
    "WITHHELD" -> string(Res.string.e1kv_note_withheld, emptyArray()) +
        note.arg?.let { " " + string(Res.string.e1kv_note_withheld_interest, arrayOf(noteAmount(it, masked))) }.orEmpty()
    "LOSS_OFFSET" -> string(Res.string.e1kv_note_loss_offset, arrayOf(noteAmount(note.arg, masked)))
    "WHT_LOSS" -> string(Res.string.e1kv_note_wht_loss, arrayOf(noteAmount(note.arg, masked)))
    "FOREIGN_WHT" -> string(Res.string.e1kv_note_foreign_wht, emptyArray())
    "WHT_GROSS" -> string(Res.string.e1kv_note_wht_gross, arrayOf(noteAmount(note.arg, masked)))
    "WHT_CAPPED" -> string(Res.string.e1kv_note_wht_capped, arrayOf(noteAmount(note.arg, masked)))
    "CRYPTO_INCOME" -> string(Res.string.e1kv_note_crypto_income, emptyArray())
    "FREIGRENZE" -> string(Res.string.e1kv_note_freigrenze, arrayOf(noteAmount(note.arg, masked)))
    "INCOMPLETE" -> string(Res.string.e1kv_note_incomplete, emptyArray())
    "DEEMED" -> string(Res.string.e1kv_note_deemed, emptyArray())
    "OWN_PROOF" -> string(Res.string.e1kv_note_own_proof, emptyArray())
    "NETSALE" -> string(Res.string.e1kv_note_netsale, emptyArray())
    "LEFTOUT" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_leftout, it) }
    "UNCOVERED" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_uncovered, it) }
    "NOTAXROW" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_notaxrow, it) }
    "SPEC" -> string(Res.string.e1kv_note_spec, emptyArray())
    "SPEC_FREI" -> string(Res.string.e1kv_note_spec_frei, arrayOf(noteAmount(note.arg, masked)))
    "SPEC_LOSS" -> string(Res.string.e1kv_note_spec_loss, arrayOf(noteAmount(note.arg, masked)))
    "OPT2022" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_opt2022, it) }
    "OPT2022ON" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_opt2022_on, it) }
    "OLDREWARD" -> note.arg?.toIntOrNull()?.let { plural(Res.plurals.e1kv_note_oldreward, it) }
    else -> null
}
