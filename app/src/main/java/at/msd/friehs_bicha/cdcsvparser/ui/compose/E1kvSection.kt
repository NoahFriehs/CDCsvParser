package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper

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
    val context = LocalContext.current
    Card(
        shape = CardCorners,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.e1kv_title, year), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.e1kv_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val rows = data?.kz.orEmpty()
            val (e1Rows, kvRows) = rows.partition { it.code == E1kvLines.E1_SPECULATION }
            if (rows.isEmpty()) {
                Text(stringResource(R.string.e1kv_none), style = MaterialTheme.typography.bodyMedium)
            }
            val blocks = listOf(null to kvRows, stringResource(R.string.e1kv_e1_heading) to e1Rows)
            blocks.forEach { (heading, block) ->
                if (block.isNotEmpty() && heading != null) {
                    Text(heading, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                }
                block.forEach { kz ->
                    val label = stringResource(kzLabel(kz.code))
                    val copied = stringResource(R.string.e1kv_copied, kz.code)
                    val onClick = kz.ref?.let { onOpen(it, "KZ ${kz.code} · $label") }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(stringResource(R.string.e1kv_kz, kz.code), style = MaterialTheme.typography.titleSmall)
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            StringHelper.formatAmountToString(kz.amountEur, 2, "EUR", false),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        IconButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("KZ ${kz.code}", E1kvLines.formAmount(kz.amountEur)))
                            onCopied(copied)
                        }) {
                            Icon(
                                painterResource(R.drawable.ic_copy_24),
                                contentDescription = stringResource(R.string.e1kv_copy, kz.code),
                            )
                        }
                    }
                }
            }
            data?.notes.orEmpty().forEach { note ->
                noteText(note)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            option2022?.let { on ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.e1kv_option_2022),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    Switch(checked = on, onCheckedChange = onOption2022)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onEditForeignTax)
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    stringResource(R.string.e1kv_wht_row),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    foreignTaxEur?.let { StringHelper.formatAmountToString(it, 2, "EUR", false) }
                        ?: stringResource(R.string.e1kv_wht_enter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExportPdf, enabled = rows.isNotEmpty()) {
                    Text(stringResource(R.string.e1kv_export_pdf))
                }
                OutlinedButton(onClick = onExportCsv, enabled = rows.isNotEmpty()) {
                    Text(stringResource(R.string.e1kv_export_csv))
                }
            }
        }
    }
}

@StringRes
fun kzLabel(code: Int): Int = when (code) {
    862 -> R.string.e1kv_kz_862
    863 -> R.string.e1kv_kz_863
    981 -> R.string.e1kv_kz_981
    994 -> R.string.e1kv_kz_994
    891 -> R.string.e1kv_kz_891
    892 -> R.string.e1kv_kz_892
    897 -> R.string.e1kv_kz_897
    898 -> R.string.e1kv_kz_898
    936 -> R.string.e1kv_kz_936
    937 -> R.string.e1kv_kz_937
    172 -> R.string.e1kv_kz_172
    174 -> R.string.e1kv_kz_174
    176 -> R.string.e1kv_kz_176
    860 -> R.string.e1kv_kz_860
    861 -> R.string.e1kv_kz_861
    899 -> R.string.e1kv_kz_899
    E1kvLines.E1_SPECULATION -> R.string.e1kv_kz_801
    else -> R.string.e1kv_kz_998
}

/** A note's EUR argument ("3000.00") in the display locale, unmasked like the PDF it also feeds. */
private fun noteAmount(arg: String?): String =
    arg?.toDoubleOrNull()?.let { StringHelper.formatAmountToString(it, 2, "", respectPrivacy = false).trim() } ?: arg.orEmpty()

/** The note's text; null for a code this build does not explain. */
@Composable
fun noteText(note: E1kvLines.Note): String? = when (note.code) {
    "FORM" -> stringResource(R.string.e1kv_note_form, note.arg.orEmpty())
    "NOFORM" -> stringResource(R.string.e1kv_note_noform, note.arg.orEmpty())
    "WITHHELD" -> stringResource(R.string.e1kv_note_withheld)
    "FOREIGN_WHT" -> stringResource(R.string.e1kv_note_foreign_wht)
    "WHT_CAPPED" -> stringResource(R.string.e1kv_note_wht_capped, noteAmount(note.arg))
    "CRYPTO_INCOME" -> stringResource(R.string.e1kv_note_crypto_income)
    "FREIGRENZE" -> stringResource(R.string.e1kv_note_freigrenze, noteAmount(note.arg))
    "INCOMPLETE" -> stringResource(R.string.e1kv_note_incomplete)
    "DEEMED" -> stringResource(R.string.e1kv_note_deemed)
    "NETSALE" -> stringResource(R.string.e1kv_note_netsale)
    "SPEC" -> stringResource(R.string.e1kv_note_spec)
    "SPEC_FREI" -> stringResource(R.string.e1kv_note_spec_frei, noteAmount(note.arg))
    "SPEC_LOSS" -> stringResource(R.string.e1kv_note_spec_loss, noteAmount(note.arg))
    "OPT2022" -> note.arg?.toIntOrNull()?.let { pluralStringResource(R.plurals.e1kv_note_opt2022, it, it) }
    "OPT2022ON" -> note.arg?.toIntOrNull()?.let { pluralStringResource(R.plurals.e1kv_note_opt2022_on, it, it) }
    "OLDREWARD" -> note.arg?.toIntOrNull()?.let { pluralStringResource(R.plurals.e1kv_note_oldreward, it, it) }
    else -> null
}
