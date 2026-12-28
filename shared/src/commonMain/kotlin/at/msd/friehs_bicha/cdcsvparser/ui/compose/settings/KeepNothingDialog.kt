package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_confirm
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_export
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_question_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import org.jetbrains.compose.resources.stringResource

/** What "Keep no data on this device" deletes, with the export first; it stays open while the export is saved. */
@Composable
fun KeepNothingDialog(onExport: () -> Unit, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.keep_nothing_question_title)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState())) {
                Text(stringResource(Res.string.keep_nothing_question))
                OutlinedButton(onClick = onExport, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.keep_nothing_export))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.keep_nothing_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
